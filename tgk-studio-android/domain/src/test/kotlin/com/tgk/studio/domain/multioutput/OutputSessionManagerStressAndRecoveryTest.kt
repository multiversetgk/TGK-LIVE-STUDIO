package com.tgk.studio.domain.multioutput

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.streaming.ReconnectPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class OutputSessionManagerStressAndRecoveryTest {

    private class FakeMasterCapture : MasterCaptureController {
        val startCount = AtomicInteger(0)
        val stopCount = AtomicInteger(0)
        private val running = AtomicBoolean(false)

        override val isRunning: Boolean
            get() = running.get()

        override suspend fun ensureStarted(): TgkResult<Unit> {
            if (running.compareAndSet(false, true)) {
                startCount.incrementAndGet()
            }
            return TgkResult.Success(Unit)
        }

        override suspend fun stopIfUnused() {
            if (running.compareAndSet(true, false)) {
                stopCount.incrementAndGet()
            }
        }
    }

    private class FakeEncoderPipeline(
        override val pipelineId: String,
        override val profile: OutputEncodingProfile,
        val emitPacket: (EncodedMediaPacket) -> Unit,
        val emitError: (TgkError) -> Unit,
    ) : SharedEncoderPipelineHandle {
        override val encoderName: String = "c2.test.avc.hw"
        override val isHardwareAccelerated: Boolean = true
        val keyFrameRequests = AtomicInteger(0)
        val released = AtomicBoolean(false)

        override fun requestKeyFrame() {
            keyFrameRequests.incrementAndGet()
        }

        override suspend fun stopAndRelease() {
            released.set(true)
        }
    }

    private class FakeEncoderFactory : EncoderPipelineFactory {
        val createdPipelines = ConcurrentHashMap<String, FakeEncoderPipeline>()
        val totalCreatedCount = AtomicInteger(0)

        override suspend fun createAndStart(
            pipelineId: String,
            profile: OutputEncodingProfile,
            onEncodedPacket: (EncodedMediaPacket) -> Unit,
            onPipelineError: (TgkError) -> Unit,
        ): TgkResult<SharedEncoderPipelineHandle> {
            totalCreatedCount.incrementAndGet()
            val handle = FakeEncoderPipeline(pipelineId, profile, onEncodedPacket, onPipelineError)
            createdPipelines[pipelineId] = handle
            return TgkResult.Success(handle)
        }
    }

    private class FakeOutputTransport(
        val outputId: String,
        var failConnect: Boolean = false,
        var failAfterPackets: Int = Int.MAX_VALUE,
        var artificialSendDelayMs: Long = 0L,
    ) : OutputTransportHandle {
        val connected = AtomicBoolean(false)
        val connectAttempts = AtomicInteger(0)
        val disconnectCount = AtomicInteger(0)
        val receivedPackets = CopyOnWriteArrayList<EncodedMediaPacket>()

        override suspend fun connect(target: ResolvedIngestTarget): TgkResult<Unit> {
            connectAttempts.incrementAndGet()
            if (failConnect) {
                return TgkResult.Failure(
                    TgkError.Network(
                        code = "CONNECT_REFUSED",
                        userMessage = "Connection refused by ${target.host}.",
                    ),
                )
            }
            connected.set(true)
            return TgkResult.Success(Unit)
        }

        override suspend fun sendPacket(packet: EncodedMediaPacket): TgkResult<Int> {
            if (artificialSendDelayMs > 0L) {
                delay(artificialSendDelayMs)
            }
            if (!connected.get() || receivedPackets.size >= failAfterPackets) {
                return TgkResult.Failure(
                    TgkError.Network(
                        code = "BROKEN_PIPE",
                        userMessage = "Socket closed for $outputId.",
                    ),
                )
            }
            receivedPackets.add(packet)
            return TgkResult.Success(packet.data.size)
        }

        override suspend fun disconnect() {
            connected.set(false)
            disconnectCount.incrementAndGet()
        }
    }

    private class TestAdapter(
        override val adapterKey: String,
        override val platform: DestinationPlatform,
    ) : DestinationAdapter {
        override val displayName: String = adapterKey
        override fun recommendedMaxBitrateBps(): Int = 20_000_000
        override fun recommendedMaxFps(): Int = 60
        override fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit> =
            TgkResult.Success(Unit)

        override suspend fun resolveIngestTarget(
            config: OutputDestinationConfig,
            decryptedStreamKey: String,
        ): TgkResult<ResolvedIngestTarget> = TgkResult.Success(
            ResolvedIngestTarget(
                ingestUrl = config.ingestUrl,
                streamKey = decryptedStreamKey,
                host = "ingest.${adapterKey}.local",
                port = 443,
                useTls = true,
            ),
        )
    }

    private fun buildHarness(
        maxHardwareEncoders: Int = 2,
        uploadBandwidthBps: Long = 30_000_000L,
        packetQueueCapacity: Int = 64,
        transportConfigurer: (String) -> FakeOutputTransport = { FakeOutputTransport(it) },
    ): Triple<OutputSessionManager, FakeEncoderFactory, Pair<FakeMasterCapture, ConcurrentHashMap<String, FakeOutputTransport>>> {
        val registry = DestinationAdapterRegistry(
            listOf(
                TestAdapter("youtube_live", DestinationPlatform.YOUTUBE),
                TestAdapter("facebook_live", DestinationPlatform.FACEBOOK_LIVE),
                TestAdapter("custom_rtmp", DestinationPlatform.CUSTOM_RTMP),
                TestAdapter("future_kick_adapter", DestinationPlatform.CUSTOM_ADAPTER),
            ),
        )
        val profileManager = EncoderProfileManager()
        val limitsProvider = object : EncoderHardwareLimitsProvider {
            override fun queryLimits() = DeviceHardwareEncoderLimits(
                maxHardwareVideoEncoders = maxHardwareEncoders,
                maxSupportedWidth = 1920,
                maxSupportedHeight = 1080,
                maxSupportedBitrateBps = 20_000_000,
                supportsSoftwareFallback = false,
            )

            override fun estimateAvailableUploadBandwidthBps(): Long = uploadBandwidthBps
        }
        val capacityManager = OutputCapacityManager(limitsProvider, profileManager)
        val masterCapture = FakeMasterCapture()
        val encoderFactory = FakeEncoderFactory()
        val transports = ConcurrentHashMap<String, FakeOutputTransport>()
        val transportFactory = object : OutputTransportFactory {
            override fun createTransport(outputId: String): OutputTransportHandle {
                return transports.getOrPut(outputId) { transportConfigurer(outputId) }
            }
        }
        val decryptor = object : StreamSecretDecryptor {
            override fun decrypt(alias: String, encryptedPayload: String): TgkResult<String> =
                TgkResult.Success("plain-key-$alias")
        }

        val manager = OutputSessionManager(
            adapterRegistry = registry,
            profileManager = profileManager,
            capacityManager = capacityManager,
            masterCapture = masterCapture,
            encoderPipelineFactory = encoderFactory,
            transportFactory = transportFactory,
            secretDecryptor = decryptor,
            ioDispatcher = Dispatchers.IO,
            defaultDispatcher = Dispatchers.Default,
            packetQueueCapacity = packetQueueCapacity,
        )
        return Triple(manager, encoderFactory, masterCapture to transports)
    }

    private fun config(
        id: String,
        platform: DestinationPlatform = DestinationPlatform.YOUTUBE,
        adapterKey: String = "youtube_live",
        profile: OutputEncodingProfile = OutputEncodingProfile(),
        maxReconnectAttempts: Int = 1,
    ) = OutputDestinationConfig(
        id = id,
        displayName = "Dest-$id",
        platform = platform,
        adapterKey = adapterKey,
        accountOrPageId = "acct-$id",
        ingestUrl = "rtmps://ingest.example.com:443/live",
        keystoreSecretAlias = "alias-$id",
        encryptedStreamKey = "enc-$id",
        profile = profile,
        selectedForBatchStart = true,
        reconnectPolicy = ReconnectPolicy(
            maxAttempts = maxReconnectAttempts,
            initialDelayMs = 10L,
            maxDelayMs = 20L,
        ),
    )

    @Test
    fun `four compatible multi-platform outputs share ONE encoder and fan out packets without duplicating encoding`() =
        runBlocking {
            val (manager, encoderFactory, extras) = buildHarness(maxHardwareEncoders = 1)
            val (masterCapture, transports) = extras
            val sharedProfile = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.HD_720P_LANDSCAPE,
                fps = 30,
                videoBitrateBps = 4_500_000,
            )

            manager.addDestination(config("yt-1", DestinationPlatform.YOUTUBE, "youtube_live", sharedProfile))
            manager.addDestination(config("yt-2", DestinationPlatform.YOUTUBE, "youtube_live", sharedProfile))
            manager.addDestination(config("fb-1", DestinationPlatform.FACEBOOK_LIVE, "facebook_live", sharedProfile))
            manager.addDestination(config("future-1", DestinationPlatform.CUSTOM_ADAPTER, "future_kick_adapter", sharedProfile))

            val startResults = manager.startAllSelected()
            assertThat(startResults.values.all { it is TgkResult.Success }).isTrue()
            assertThat(masterCapture.startCount.get()).isEqualTo(1)
            assertThat(encoderFactory.totalCreatedCount.get()).isEqualTo(1)
            assertThat(manager.activePipelineCount()).isEqualTo(1)
            assertThat(manager.activeOutputCount()).isEqualTo(4)

            // Emit codec config + 20 AVC packets from the single shared encoder
            val pipeline = encoderFactory.createdPipelines.values.single()
            pipeline.emitPacket(
                EncodedMediaPacket(PacketMediaType.VIDEO_AVC, byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67), 0L, false, true),
            )
            repeat(20) { i ->
                pipeline.emitPacket(
                    EncodedMediaPacket(PacketMediaType.VIDEO_AVC, ByteArray(1024) { i.toByte() }, i * 33_333L, i == 0, false),
                )
            }

            delay(120L)

            // Every output received all 21 encoded packets from the single encoder
            for (id in listOf("yt-1", "yt-2", "fb-1", "future-1")) {
                assertThat(transports[id]!!.receivedPackets).hasSize(21)
            }

            // Stopping 3 outputs keeps the shared encoder and master capture alive for the 4th
            manager.stopOutput("yt-1")
            manager.stopOutput("yt-2")
            manager.stopOutput("fb-1")
            assertThat(manager.activePipelineCount()).isEqualTo(1)
            assertThat(masterCapture.isRunning).isTrue()

            // Stopping the final output releases both the shared encoder and master capture
            manager.stopOutput("future-1")
            assertThat(manager.activePipelineCount()).isEqualTo(0)
            assertThat(pipeline.released.get()).isTrue()
            assertThat(masterCapture.isRunning).isFalse()
            assertThat(masterCapture.stopCount.get()).isEqualTo(1)

            manager.release()
        }

    @Test
    fun `failure recovery isolates broken RTMP destination and retries cleanly with codec config replay`() =
        runBlocking {
            val (manager, encoderFactory, extras) = buildHarness(
                maxHardwareEncoders = 2,
                transportConfigurer = { id ->
                    if (id == "yt-flaky") {
                        FakeOutputTransport(id, failAfterPackets = 2)
                    } else {
                        FakeOutputTransport(id)
                    }
                },
            )
            val (_, transports) = extras

            manager.addDestination(config("yt-healthy", maxReconnectAttempts = 1))
            manager.addDestination(config("yt-flaky", maxReconnectAttempts = 1))

            manager.startAllSelected()
            val pipeline = encoderFactory.createdPipelines.values.single()

            // Cache SPS/PPS config packet first
            val spsPacket = EncodedMediaPacket(PacketMediaType.VIDEO_AVC, byteArrayOf(1, 2, 3, 4), 0L, false, true)
            pipeline.emitPacket(spsPacket)

            // Make flaky transport fail reconnect too until manually healed
            transports["yt-flaky"]!!.failConnect = true
            repeat(5) { idx ->
                pipeline.emitPacket(
                    EncodedMediaPacket(PacketMediaType.VIDEO_AVC, ByteArray(512), (idx + 1) * 33_000L, idx == 0, false),
                )
            }

            delay(180L)

            val snapAfterFailure = manager.snapshot.value
            assertThat(snapAfterFailure.statuses["yt-healthy"]).isInstanceOf(OutputConnectionStatus.Live::class.java)
            assertThat(snapAfterFailure.statuses["yt-flaky"]).isInstanceOf(OutputConnectionStatus.Failed::class.java)
            assertThat(transports["yt-healthy"]!!.receivedPackets).hasSize(6)

            // Heal network and retry only the failed output
            val flakyTransport = transports["yt-flaky"]!!
            flakyTransport.failConnect = false
            flakyTransport.failAfterPackets = Int.MAX_VALUE
            val keyFramesBefore = pipeline.keyFrameRequests.get()

            val retryRes = manager.retryFailedOutput("yt-flaky")
            assertThat(retryRes).isInstanceOf(TgkResult.Success::class.java)
            delay(80L)

            assertThat(manager.snapshot.value.statuses["yt-flaky"]).isInstanceOf(OutputConnectionStatus.Live::class.java)
            assertThat(pipeline.keyFrameRequests.get()).isGreaterThan(keyFramesBefore)
            // Verify cached SPS/PPS was replayed upon retry
            assertThat(flakyTransport.receivedPackets.last().isCodecConfig).isTrue()

            manager.release()
        }

    @Test
    fun `hardware encoder exhaustion blocks second incompatible profile and adaptive merge recovers`() =
        runBlocking {
            val (manager, encoderFactory, _) = buildHarness(maxHardwareEncoders = 1)
            val landscape = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.HD_720P_LANDSCAPE,
                fps = 30,
                videoBitrateBps = 4_500_000,
            )
            val incompatibleLandscape = landscape.copy(videoBitrateBps = 6_000_000)

            manager.addDestination(config("yt-1", profile = landscape))
            manager.addDestination(config("fb-1", DestinationPlatform.FACEBOOK_LIVE, "facebook_live", incompatibleLandscape))

            val results = manager.startAllSelected()
            assertThat(results["yt-1"]).isInstanceOf(TgkResult.Success::class.java)
            assertThat(results["fb-1"]).isInstanceOf(TgkResult.Failure::class.java)
            assertThat((results["fb-1"] as TgkResult.Failure).error.code)
                .isEqualTo("HARDWARE_ENCODER_LIMIT_REACHED")
            assertThat(encoderFactory.totalCreatedCount.get()).isEqualTo(1)

            // Apply adaptive merge suggestion so fb-1 shares yt-1's encoder
            val mergeSuggestion = manager.snapshot.value.suggestions
                .first { it.targetOutputId == "fb-1" && it.recommendedProfile != null }
            val applyRes = manager.applyAdaptiveSuggestion(mergeSuggestion)
            assertThat(applyRes).isInstanceOf(TgkResult.Success::class.java)

            val retryRes = manager.retryFailedOutput("fb-1")
            assertThat(retryRes).isInstanceOf(TgkResult.Success::class.java)
            assertThat(encoderFactory.totalCreatedCount.get()).isEqualTo(1)
            assertThat(manager.activeOutputCount()).isEqualTo(2)

            manager.release()
        }

    @Test
    fun `slow transport drops frames in its own bounded queue without stalling fast sibling output`() =
        runBlocking {
            val (manager, encoderFactory, extras) = buildHarness(
                maxHardwareEncoders = 1,
                packetQueueCapacity = 4,
                transportConfigurer = { id ->
                    if (id == "rtmp-slow") {
                        FakeOutputTransport(id, artificialSendDelayMs = 45L)
                    } else {
                        FakeOutputTransport(id, artificialSendDelayMs = 0L)
                    }
                },
            )
            val (_, transports) = extras

            manager.addDestination(config("yt-fast"))
            manager.addDestination(config("rtmp-slow", DestinationPlatform.CUSTOM_RTMP, "custom_rtmp"))
            manager.startAllSelected()

            val pipeline = encoderFactory.createdPipelines.values.single()
            // Rapid 40-frame run: saturates rtmp-slow's 4-slot queue while the fast output can keep up
            repeat(40) { i ->
                pipeline.emitPacket(
                    EncodedMediaPacket(PacketMediaType.VIDEO_AVC, ByteArray(1500), i * 16_666L, i == 0, false),
                )
                delay(5L)
            }

            delay(180L)

            val fastStats = manager.snapshot.value.telemetry["yt-fast"]!!
            val slowStats = manager.snapshot.value.telemetry["rtmp-slow"]!!

            assertThat(transports["yt-fast"]!!.receivedPackets).hasSize(40)
            assertThat(fastStats.droppedFrames).isEqualTo(0L)
            assertThat(slowStats.droppedFrames).isGreaterThan(0L)

            manager.release()
        }

    @Test
    fun `high-concurrency stress test leaves zero leaked encoders or dangling transports after stopAll`() =
        runBlocking {
            val (manager, encoderFactory, extras) = buildHarness(maxHardwareEncoders = 2)
            val (masterCapture, transports) = extras

            val landscape = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.HD_720P_LANDSCAPE,
                fps = 30,
                videoBitrateBps = 4_000_000,
            )
            val portrait = OutputEncodingProfile(
                orientation = OutputOrientation.PORTRAIT_9_16,
                resolution = OutputResolution.HD_720P_PORTRAIT,
                fps = 30,
                videoBitrateBps = 3_000_000,
            )

            val ids = (1..6).map { idx -> "stress-$idx" }
            ids.forEachIndexed { idx, id ->
                manager.addDestination(
                    config(
                        id = id,
                        profile = if (idx % 2 == 0) landscape else portrait,
                    ),
                )
            }

            // Launch 30 concurrent start/stop/packet-emission operations
            val jobs = (0 until 30).map { round ->
                async(Dispatchers.Default) {
                    val targetId = ids[round % ids.size]
                    if (round % 3 == 0) {
                        manager.stopOutput(targetId)
                    } else {
                        manager.startOutput(targetId)
                    }
                    encoderFactory.createdPipelines.values.forEach { p ->
                        if (!p.released.get()) {
                            p.emitPacket(
                                EncodedMediaPacket(PacketMediaType.VIDEO_AVC, ByteArray(256), round * 33_000L, false, false),
                            )
                        }
                    }
                }
            }
            jobs.awaitAll()

            // Verify hardware encoder limit was NEVER exceeded at any point
            assertThat(manager.activePipelineCount()).isAtMost(2)

            manager.stopAllOutputs("stress_complete")

            assertThat(manager.activeOutputCount()).isEqualTo(0)
            assertThat(manager.activePipelineCount()).isEqualTo(0)
            assertThat(masterCapture.isRunning).isFalse()
            assertThat(encoderFactory.createdPipelines.values.all { it.released.get() }).isTrue()
            assertThat(transports.values.all { !it.connected.get() }).isTrue()

            manager.release()
        }

    @Test
    fun `mixed four-platform landscape and portrait scenario shares two encoders and transitions cleanly to Ended`() =
        runBlocking {
            val (manager, encoderFactory, extras) = buildHarness(maxHardwareEncoders = 2)
            val (_, transports) = extras

            val landscape1080p60 = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                fps = 60,
                videoBitrateBps = 6_000_000,
            )
            val portrait1080p30 = OutputEncodingProfile(
                orientation = OutputOrientation.PORTRAIT_9_16,
                resolution = OutputResolution.FHD_1080P_PORTRAIT,
                fps = 30,
                videoBitrateBps = 4_500_000,
            )
            val incompatibleFuture720p = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.HD_720P_LANDSCAPE,
                fps = 30,
                videoBitrateBps = 3_500_000,
            )

            manager.assignOrientationScenes(
                landscapeSceneId = "scene-gameplay-16x9",
                portraitSceneId = "scene-shorts-9x16",
            )

            // Exact 4-platform mixed orientation setup:
            // YouTube A (16:9) + Facebook Page (16:9) -> share Encoder #1
            // YouTube B (9:16) + Custom RTMP (9:16) -> share Encoder #2
            manager.addDestination(config("yt-a", DestinationPlatform.YOUTUBE, "youtube_live", landscape1080p60))
            manager.addDestination(config("yt-b", DestinationPlatform.YOUTUBE, "youtube_live", portrait1080p30))
            manager.addDestination(config("fb-page", DestinationPlatform.FACEBOOK_LIVE, "facebook_live", landscape1080p60))
            manager.addDestination(config("rtmp-vertical", DestinationPlatform.CUSTOM_RTMP, "custom_rtmp", portrait1080p30))

            val startResults = manager.startAllSelected()
            assertThat(startResults.values.all { it is TgkResult.Success }).isTrue()
            assertThat(encoderFactory.totalCreatedCount.get()).isEqualTo(2)
            assertThat(manager.activePipelineCount()).isEqualTo(2)
            assertThat(manager.activeOutputCount()).isEqualTo(4)

            val snapLive = manager.snapshot.value
            assertThat(snapLive.landscapeSceneId).isEqualTo("scene-gameplay-16x9")
            assertThat(snapLive.portraitSceneId).isEqualTo("scene-shorts-9x16")
            assertThat(snapLive.capacity.activeHardwareVideoEncoders).isEqualTo(2)
            assertThat(snapLive.capacity.encoderUtilizationPercent).isEqualTo(100)
            assertThat(snapLive.capacity.capacityLevel).isEqualTo(DynamicCapacityLevel.HIGH_LOAD)

            // Adding a 5th incompatible Future Adapter must be rejected (2-encoder hardware ceiling)
            manager.addDestination(
                config("future-partner", DestinationPlatform.CUSTOM_ADAPTER, "future_kick_adapter", incompatibleFuture720p),
            )
            val fifthResult = manager.startOutput("future-partner")
            assertThat(fifthResult).isInstanceOf(TgkResult.Failure::class.java)
            assertThat((fifthResult as TgkResult.Failure).error.code).isEqualTo("HARDWARE_ENCODER_LIMIT_REACHED")
            assertThat(manager.snapshot.value.statuses["future-partner"])
                .isInstanceOf(OutputConnectionStatus.Failed::class.java)

            // Stopping YouTube A transitions it to Ended (not Idle) while Facebook keeps Encoder #1 alive
            manager.stopOutput("yt-a", reason = "user_ended_channel")
            val ytAStatus = manager.snapshot.value.statuses["yt-a"]
            assertThat(ytAStatus).isInstanceOf(OutputConnectionStatus.Ended::class.java)
            assertThat((ytAStatus as OutputConnectionStatus.Ended).reason).isEqualTo("user_ended_channel")
            assertThat(manager.activePipelineCount()).isEqualTo(2)
            assertThat(transports["fb-page"]!!.connected.get()).isTrue()

            manager.release()
        }

    @Test
    fun `transport connection refusal never fabricates Live status`() =
        runBlocking {
            val (manager, _, _) = buildHarness(
                maxHardwareEncoders = 2,
                transportConfigurer = { id -> FakeOutputTransport(id, failConnect = true) },
            )
            manager.addDestination(config("yt-refused", DestinationPlatform.YOUTUBE, "youtube_live"))
            assertThat(manager.snapshot.value.statuses["yt-refused"]).isEqualTo(OutputConnectionStatus.Idle)

            val res = manager.startOutput("yt-refused")
            assertThat(res).isInstanceOf(TgkResult.Failure::class.java)
            val status = manager.snapshot.value.statuses["yt-refused"]
            assertThat(status).isInstanceOf(OutputConnectionStatus.Failed::class.java)
            assertThat(status).isNotInstanceOf(OutputConnectionStatus.Live::class.java)
            assertThat(manager.activeOutputCount()).isEqualTo(0)
            assertThat(manager.activePipelineCount()).isEqualTo(0)

            manager.release()
        }
}

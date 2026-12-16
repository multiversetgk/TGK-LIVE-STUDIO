import React, { useEffect, useRef, useState } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { SceneTransitionType, StudioScene } from '../../studio/studioEngine';

interface SceneTransitionProps {
  fromScene: StudioScene | null;
  toScene: StudioScene;
  overlays: React.ReactNode; // The new scene's overlays
  onComplete: () => void;
  className?: string;
}

const transitionVariants: Record<SceneTransitionType, {
  initial: any;
  animate: any;
  exit: any;
  transition: any;
}> = {
  CUT: {
    initial: { opacity: 1 },
    animate: { opacity: 1 },
    exit: { opacity: 0 },
    transition: { duration: 0.05 },
  },
  CROSSFADE: {
    initial: { opacity: 0 },
    animate: { opacity: 1 },
    exit: { opacity: 0 },
    transition: { duration: 0.35, ease: 'easeInOut' },
  },
  DIP_TO_COLOR: {
    initial: { opacity: 0, scale: 0.95 },
    animate: { opacity: 1, scale: 1 },
    exit: { opacity: 0, scale: 1.05 },
    transition: { duration: 0.4, ease: 'easeInOut' },
  },
  SLIDE_LEFT: {
    initial: { opacity: 0, x: 100 },
    animate: { opacity: 1, x: 0 },
    exit: { opacity: 0, x: -100 },
    transition: { duration: 0.4, ease: 'easeOut' },
  },
  SLIDE_RIGHT: {
    initial: { opacity: 0, x: -100 },
    animate: { opacity: 1, x: 0 },
    exit: { opacity: 0, x: 100 },
    transition: { duration: 0.4, ease: 'easeOut' },
  },
  SLIDE_UP: {
    initial: { opacity: 0, y: 100 },
    animate: { opacity: 1, y: 0 },
    exit: { opacity: 0, y: -100 },
    transition: { duration: 0.4, ease: 'easeOut' },
  },
  SLIDE_DOWN: {
    initial: { opacity: 0, y: -100 },
    animate: { opacity: 1, y: 0 },
    exit: { opacity: 0, y: 100 },
    transition: { duration: 0.4, ease: 'easeOut' },
  },
  WIPE_LEFT: {
    initial: { opacity: 0, clipPath: 'inset(0 0 0 100%)' },
    animate: { opacity: 1, clipPath: 'inset(0 0 0 0%)' },
    exit: { opacity: 0, clipPath: 'inset(0 100% 0 0%)' },
    transition: { duration: 0.5, ease: 'easeInOut' },
  },
  WIPE_RIGHT: {
    initial: { opacity: 0, clipPath: 'inset(0 100% 0 0%)' },
    animate: { opacity: 1, clipPath: 'inset(0 0% 0 0%)' },
    exit: { opacity: 0, clipPath: 'inset(0 0 0 100%)' },
    transition: { duration: 0.5, ease: 'easeInOut' },
  },
  WIPE_UP: {
    initial: { opacity: 0, clipPath: 'inset(100% 0 0 0%)' },
    animate: { opacity: 1, clipPath: 'inset(0% 0 0 0%)' },
    exit: { opacity: 0, clipPath: 'inset(0 0 100% 0%)' },
    transition: { duration: 0.5, ease: 'easeInOut' },
  },
  WIPE_DOWN: {
    initial: { opacity: 0, clipPath: 'inset(0 0 100% 0%)' },
    animate: { opacity: 1, clipPath: 'inset(0% 0 0 0%)' },
    exit: { opacity: 0, clipPath: 'inset(100% 0 0 0%)' },
    transition: { duration: 0.5, ease: 'easeInOut' },
  },
  ZOOM: {
    initial: { opacity: 0, scale: 1.2 },
    animate: { opacity: 1, scale: 1 },
    exit: { opacity: 0, scale: 0.8 },
    transition: { duration: 0.4, ease: 'easeOut' },
  },
  STINGER_FLASH: {
    initial: { opacity: 0, scale: 1 },
    animate: { opacity: 1, scale: 1 },
    exit: { opacity: 0, scale: 1 },
    transition: { duration: 0.3, ease: 'easeInOut' },
  },
  STINGER_CUSTOM: {
    initial: { opacity: 0, scale: 1 },
    animate: { opacity: 1, scale: 1 },
    exit: { opacity: 0, scale: 1 },
    transition: { duration: 0.3, ease: 'easeInOut' },
  },
};

const getTransitionConfig = (type: SceneTransitionType, durationMs: number) => {
  const base = transitionVariants[type] || transitionVariants.CUT;
  return {
    ...base,
    transition: {
      ...base.transition,
      duration: durationMs / 1000,
    },
  };
};

export const SceneTransition: React.FC<SceneTransitionProps> = ({
  fromScene,
  toScene,
  overlays,
  onComplete,
  className = '',
}) => {
  const transitionType = toScene.transition ?? 'CROSSFADE';
  const duration = toScene.transitionDurationMs ?? 350;
  const config = getTransitionConfig(transitionType, duration);
  const isStinger = transitionType === 'STINGER_FLASH' || transitionType === 'STINGER_CUSTOM';
  const stingerVideoUrl = toScene.stingerVideoUrl;
  const stingerAudioUrl = toScene.stingerAudioUrl;
  const stingerOffset = toScene.stingerOffsetMs ?? 0;

  const [stingerPhase, setStingerPhase] = useState<'idle' | 'playing' | 'cut' | 'done'>('idle');
  const videoRef = useRef<HTMLVideoElement>(null);
  const audioRef = useRef<HTMLAudioElement>(null);
  const cutTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  useEffect(() => {
    if (!fromScene) {
      // First scene - no transition needed
      onComplete();
      return;
    }

    if (isStinger && stingerVideoUrl) {
      setStingerPhase('playing');
      const video = videoRef.current;
      if (video) {
        video.currentTime = 0;
        video.play().catch(() => {});

        // Cut at stinger offset
        cutTimeoutRef.current = setTimeout(() => {
          setStingerPhase('cut');
          // Give a bit more time for stinger to finish visually
          setTimeout(() => {
            setStingerPhase('done');
            onComplete();
          }, 200);
        }, stingerOffset);
      }

      // Play audio if provided
      if (stingerAudioUrl) {
        const audio = new Audio(stingerAudioUrl);
        audioRef.current = audio;
        audio.volume = 0.8;
        audio.play().catch(() => {});
      }
    }

    // For non-stinger transitions, complete after animation duration
    if (!isStinger) {
      const timer = setTimeout(() => {
        onComplete();
      }, duration + 50);
      return () => clearTimeout(timer);
    }

    return () => {
      if (cutTimeoutRef.current) clearTimeout(cutTimeoutRef.current);
      if (videoRef.current) {
        videoRef.current.pause();
        videoRef.current.src = '';
      }
      if (audioRef.current) {
        audioRef.current.pause();
        audioRef.current.src = '';
      }
    };
  }, [fromScene, toScene, isStinger, stingerVideoUrl, stingerOffset, duration, onComplete]);

  const motionProps = config;

  return (
    <AnimatePresence mode="wait">
      {/* Stinger Video Overlay */}
      {isStinger && stingerVideoUrl && stingerPhase !== 'done' && (
        <motion.video
          ref={videoRef}
          src={stingerVideoUrl}
          autoPlay
          playsInline
          className="absolute inset-0 w-full h-full object-cover pointer-events-none z-50"
          style={{ opacity: stingerPhase === 'playing' ? 1 : 0 }}
          initial={{ opacity: 0 }}
          animate={{ opacity: stingerPhase === 'playing' ? 1 : 0 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.15 }}
        />
      )}

      {/* Flash overlay for STINGER_FLASH */}
      {isStinger && transitionType === 'STINGER_FLASH' && stingerPhase === 'playing' && (
        <motion.div
          className="absolute inset-0 bg-white z-40 pointer-events-none"
          initial={{ opacity: 0 }}
          animate={{ opacity: 0.9 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.1, ease: 'easeOut' }}
        />
      )}

      {/* Main scene content with transition */}
      <motion.div
        className={className}
        initial={motionProps.initial}
        animate={motionProps.animate}
        exit={motionProps.exit}
        transition={motionProps.transition}
      >
        {overlays}
      </motion.div>
    </AnimatePresence>
  );
};

export default SceneTransition;
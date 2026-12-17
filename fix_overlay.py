with open('src/components/studio/OverlayCanvasRenderer.tsx', 'r') as f:
    lines = f.readlines()

# 1. Find the line with 'return (' after layerRotation
insert_idx = None
for i, line in enumerate(lines):
    if 'const layerRotation = layer.rotationDeg ?? 0;' in line:
        for j in range(i+1, len(lines)):
            if '          return (' in lines[j]:
                insert_idx = j
                break
        break

if insert_idx is None:
    print('Could not find return statement')
    exit(1)

print(f'Insert at line {insert_idx+1}')

# Read the layerContent computation code
layer_content_code = '''          // Compute layer content as a variable to avoid TypeScript parser issues with deep ternary chains in JSX
          const layerContent = (() => {
            if (isTicker) {
              return (
                <div className="flex h-full w-full items-center overflow-hidden border-t border-[#7C3AED]/45 bg-[#090B14]/92 px-3 py-1 font-mono text-[10px] text-[#22D3EE] whitespace-nowrap">
                  <span className="inline-block truncate max-w-full">{layer.content}</span>
                </div>
              );
            }

            if (layer.animatedTextStyle === 'LIVE_ANNOUNCEMENT') {
              const liveAnnouncementTextClass = `truncate font-bold text-white leading-tight ${compact ? 'text-[10px]' : 'text-xs'}`;
              return (
                <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#EF4444]/65 bg-[#120B14]/92 px-3 py-1.5 backdrop-blur-sm">
                  <div className="font-mono text-[8px] font-bold uppercase tracking-widest text-[#FCA5A5]">
                    LIVE ANNOUNCEMENT
                  </div>
                  <div className={liveAnnouncementTextClass}>
                    {layer.content}
                  </div>
                  {layer.subtext && (
                    <div className="truncate text-[9px] text-[#CBD5E1] mt-0.5">{layer.subtext}</div>
                  )}
                </div>
              );
            }

            if (sourceType === 'QR_CODE') {
              return <QrCodeOverlayCard layer={layer} compact={compact} />;
            }

            if ((sourceType === 'PNG' || sourceType === 'JPEG' || sourceType === 'GIF') && layer.assetUrl) {
              return (
                <div className="inline-flex h-full w-full flex-col items-start justify-center rounded-md overflow-hidden border border-[#22D3EE]/30 bg-[#0B0E14]/50">
                  {sourceType === 'GIF' ? (
                    <img
                      src={layer.assetUrl}
                      alt={layer.title}
                      referrerPolicy="no-referrer"
                      className="h-full w-full object-contain select-none animate-none"
                      draggable={false}
                      style={{ imageRendering: 'crisp-edges' }}
                    />
                  ) : (
                    <img
                      src={layer.assetUrl}
                      alt={layer.title}
                      referrerPolicy="no-referrer"
                      className="h-full w-full object-contain select-none"
                      draggable={false}
                    />
                  )}
                </div>
              );
            }

            if (sourceType === 'LOCAL_VIDEO' || sourceType === 'VIDEO_PLAYLIST') {
              return (
                <div className="flex h-full w-full items-center rounded-lg border border-[#7C3AED]/55 bg-[#0B0D16]/90 p-2 backdrop-blur-sm">
                  {layer.assetUrl && layer.assetUrl.startsWith('blob:') ? (
                    <video
                      src={layer.assetUrl}
                      autoPlay
                      loop
                      muted
                      playsInline
                      className="h-full w-full rounded object-cover"
                    />
                  ) : (
                    <div className="flex items-center gap-2 min-w-0">
                      <PlaySquare className="h-4 w-4 shrink-0 text-[#22D3EE]" />
                      <div className="min-w-0">
                        <div className="truncate font-semibold text-white text-[11px]">
                          {layer.content || layer.title}
                        </div>
                        <div className="font-mono text-[9px] text-[#22D3EE]">
                          {sourceType === 'VIDEO_PLAYLIST'
                            ? `PLAYLIST · ${layer.playlistItems?.length || 2} CLIPS`
                            : 'HARDWARE VIDEO LOOP'}
                      </div>
                    </div>
                  </div>
                </div>
              );
            }

            if (sourceType === 'IMAGE_PLAYLIST') {
              return (
                <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#8B5CF6]/55 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                  <div className="flex items-center gap-1.5">
                    <Images className="h-3.5 w-3.5 text-[#C084FC]" />
                    <span className="truncate text-[11px] font-semibold text-white">
                      {layer.content || layer.title}
                    </span>
                  </div>
                  <div className="font-mono text-[9px] text-[#CBD5E1]">
                    SLIDESHOW · {layer.playlistItems?.length || 3} SLIDES
                  </div>
                </div>
              );
            }

            if (sourceType === 'AUDIO_ASSET') {
              return (
                <div className="flex h-full w-full items-center gap-1.5 rounded-lg border border-[#22D3EE]/40 bg-[#0B0D16]/88 px-2.5 py-1 backdrop-blur-sm">
                  <Music className="h-3.5 w-3.5 shrink-0 text-[#22D3EE]" />
                  <div className="min-w-0">
                    <div className="truncate text-[10px] font-semibold text-white">
                      {layer.content || layer.title}
                    </div>
                    <div className="font-mono text-[8px] text-[#94A3B8]">
                      {layer.licenseId ?? 'CC0-1.0'} · 48kHz BUS
                    </div>
                  </div>
                </div>
              );
            }

            if (sourceType === 'WEB_WIDGET') {
              return (
                <iframe
                  src={layer.assetUrl || layer.subtext || 'https://tgkstudio.app/widgets/chat'}
                  title={layer.title}
                  className="h-full w-full rounded-lg border border-[#22D3EE]/30 bg-[#0B0D14] overflow-hidden"
                  sandbox="allow-scripts allow-same-origin allow-forms allow-popups allow-modals allow-top-navigation-by-user-activation"
                  referrerPolicy="no-referrer"
                  allow="camera; microphone; autoplay; clipboard-write"
                  loading="lazy"
                  style={{ backgroundColor: '#0B0D14' }}
                />
              );
            }

            if (sourceType === 'EXTERNAL_RTMP') {
              return (
                <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#7C3AED]/60 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                  <div className="flex items-center gap-1.5">
                    <RadioIcon className="h-3.5 w-3.5 shrink-0 text-[#EC4899]" />
                    <span className="truncate text-[10px] font-semibold text-white">
                      {layer.content || layer.title}
                    </span>
                  </div>
                  <div className="truncate font-mono text-[9px] text-[#22D3EE]">
                    RTMP INGEST · LIVE FEED
                  </div>
                </div>
              );
            }

            if (layer.kind === 'WATERMARK' ||
              sourceType === 'LOGO' ||
              layer.animatedTextStyle === 'CHANNEL_BRANDING') {
              return (
                <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#7C3AED]/55 bg-[#0B0D16]/88 px-2.5 py-1.5 backdrop-blur-sm">
                  <div className={`truncate font-mono font-extrabold tracking-wider text-[#22D3EE] ${compact ? 'text-[9px]' : 'text-[11px]'}`}>
                    {layer.content || 'TGK LIVE'}
                  </div>
                  {layer.subtext && (
                    <div className={`truncate font-mono text-[#E9D5FF] ${compact ? 'text-[7px]' : 'text-[9px]'`}>
                      {layer.subtext}
                    </div>
                  )}
                </div>
              );
            }

            if (layer.kind === 'TICKER' || layer.animatedTextStyle === 'SCROLLING_TICKER') {
              return (
                <div className="flex h-full w-full items-center overflow-hidden border-t border-[#7C3AED]/45 bg-[#090B14]/92 px-3 py-1 font-mono text-[10px] text-[#22D3EE] whitespace-nowrap">
                  <span className="inline-block truncate max-w-full">{layer.content}</span>
                </div>
              );
            }

            if (layer.animatedTextStyle === 'LIVE_ANNOUNCEMENT') {
              const liveAnnouncementTextClass = `truncate font-bold text-white leading-tight ${compact ? 'text-[10px]' : 'text-xs'}`;
              return (
                <div className="flex h-full w-full flex-col justify-center rounded-lg border border-[#EF4444]/65 bg-[#120B14]/92 px-3 py-1.5 backdrop-blur-sm">
                  <div className="font-mono text-[8px] font-bold uppercase tracking-widest text-[#FCA5A5]">
                    LIVE ANNOUNCEMENT
                  </div>
                  <div className={liveAnnouncementTextClass}>
                    {layer.content}
                  </div>
                  {layer.subtext && (
                    <div className="truncate text-[9px] text-[#CBD5E1] mt-0.5">{layer.subtext}</div>
                  )}
                </div>
              );
            }

            return (
              <div className="flex h-full w-full items-center gap-2 rounded-lg border border-[#8B5CF6]/55 bg-[#0B0D16]/90 px-2.5 py-1.5 backdrop-blur-sm">
                <span className="truncate font-mono font-bold text-[#22D3EE] text-[11px]">
                  {layer.content || '@tgkstudio'}
                </span>
                {layer.subtext && (
                  <span className="truncate text-[9px] text-[#CBD5E1]">{layer.subtext}</span>
                )}
              </div>
            );
          })();

          return (
'''

# Insert the layerContent computation before the return statement
new_lines = lines[:insert_idx] + [layer_content_code] + lines[insert_idx:]

# Now replace the ternary chain (lines 661-806) with {layerContent}
# Find the start and end of the ternary chain in the new lines
start = None
end = None
for i, line in enumerate(new_lines):
    if '{sourceType === \'QR_CODE\' ? (' in line:
        start = i
        break

end = None
for i in range(660, len(new_lines)):
    if '                )}' in new_lines[i] and i + 1 < len(new_lines) and '              </div>' in new_lines[i+1]:
        end = i
        break

if start is not None and end is not None:
    print(f'Ternary chain: start={start+1}, end={end+1}')
    new_content = '                {layerContent}\n'
    final_lines = new_lines[:start] + [new_content] + new_lines[end+1:]
    
    with open('src/components/studio/OverlayCanvasRenderer.tsx', 'w') as f:
        f.writelines(final_lines)
    print('Done!')
else:
    print(f'Could not find ternary chain: start={start}, end={end}')
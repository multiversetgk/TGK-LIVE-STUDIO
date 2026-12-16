export const TGK_COLORS = {
  bg: '#08090F',
  surface: '#11131E',
  border: '#262940',
  borderHighlight: '#7C3AED',
  text: '#F8FAFC',
  textMuted: '#94A3B8',
  accent: '#22D3EE',        // cyan
  accentGlow: 'rgba(34, 211, 238, 0.3)',
  neon: '#CCFF00',          // lime/yellow
  neonGlow: 'rgba(204, 255, 0, 0.4)',
  success: '#10B981',       // green
  danger: '#EF4444',        // red
  purple: '#8B5CF6',
  pink: '#EC4899',
} as const;

export const TGK_SHADOWS = {
  glow: '0 0 20px rgba(204, 255, 0, 0.15)',
  glowStrong: '0 0 40px rgba(204, 255, 0, 0.35)',
  inset: 'inset 0 0 20px rgba(0, 0, 0, 0.6)',
} as const;

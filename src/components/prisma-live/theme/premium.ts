/**
 * Prism Live Premium Design System
 * Cohesive, premium design tokens for unified studio experience
 */

export const premiumColors = {
  // Core brand - Professional Streaming App Palette
  brand: {
    primary: '#00E5FF',      // Cyan - Live indicator, primary actions
    primaryDim: '#00B8CC',
    secondary: '#CCFF00',    // Lime - Accent, highlights
    accent: '#A855F7',       // Purple - Premium, creative
    pink: '#EC4899',         // Pink - Alerts, donations
  },

  // Semantic
  semantic: {
    success: '#10B981',
    warning: '#F59E0B',
    danger: '#EF4444',
    info: '#3B82F6',
  },

  // Surface layers (elevated depth)
  surface: {
    base: '#08090F',           // Deepest background
    elevated: '#0E1018',       // Cards, panels
    overlay: '#14161F',        // Modals, dropdowns
    interactive: '#1A1D2E',    // Hover states
    border: '#1E2136',         // Default borders
    borderBright: '#2D314A',   // Hover borders
    borderFocus: '#00E5FF',    // Focus rings (cyan)
  },

  // Text hierarchy
  text: {
    primary: '#F8FAFC',        // Headlines
    secondary: '#CBD5E1',      // Body
    muted: '#94A3B8',          // Labels, hints
    disabled: '#5E6A85',       // Disabled
    inverse: '#08090F',        // On brand colors
    onBrand: '#08090F',        // On cyan/lime
  },

  // Glow system - Cyan primary glow
  glow: {
    brand: 'rgba(0, 229, 255, 0.35)',
    brandStrong: 'rgba(0, 229, 255, 0.55)',
    cyan: 'rgba(34, 211, 238, 0.3)',
    lime: 'rgba(204, 255, 0, 0.3)',
    purple: 'rgba(168, 85, 247, 0.25)',
    red: 'rgba(239, 68, 68, 0.3)',
    green: 'rgba(16, 185, 129, 0.3)',
    subtle: 'rgba(255, 255, 255, 0.03)',
  },

  // Chart/visualization
  chart: {
    grid: 'rgba(30, 33, 54, 0.5)',
    axis: 'rgba(148, 163, 184, 0.3)',
    tooltip: '#0E1018',
  },
} as const;

// Spacing scale (4px base)
export const spacing = {
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 24,
  '2xl': 32,
  '3xl': 48,
  '4xl': 64,
} as const;

// Border radius
export const radius = {
  sm: 6,
  md: 10,
  lg: 14,
  xl: 18,
  '2xl': 24,
  full: 9999,
} as const;

// Shadows (layered depth)
export const shadows = {
  // Card elevations
  card: '0 2px 8px rgba(0,0,0,0.25), 0 1px 2px rgba(0,0,0,0.15)',
  cardHover: '0 8px 24px rgba(0,0,0,0.35), 0 2px 6px rgba(0,0,0,0.2)',
  cardActive: '0 12px 32px rgba(0,0,0,0.4), 0 4px 8px rgba(0,0,0,0.25)',

  // Glow variants
  glowBrand: '0 0 24px rgba(204, 255, 0, 0.25), 0 0 48px rgba(204, 255, 0, 0.1)',
  glowBrandStrong: '0 0 32px rgba(204, 255, 0, 0.4), 0 0 64px rgba(204, 255, 0, 0.2)',
  glowCyan: '0 0 20px rgba(34, 211, 238, 0.25)',
  glowRed: '0 0 20px rgba(239, 68, 68, 0.25)',
  glowGreen: '0 0 20px rgba(16, 185, 129, 0.25)',

  // Inner
  inner: 'inset 0 1px 2px rgba(0,0,0,0.3), inset 0 -1px 1px rgba(255,255,255,0.02)',
  innerDeep: 'inset 0 2px 8px rgba(0,0,0,0.4)',

  // Focus
  focus: '0 0 0 2px rgba(204, 255, 0, 0.3), 0 0 0 4px rgba(8, 9, 15, 0.8)',
} as const;

// Transitions
export const transitions = {
  fast: '120ms cubic-bezier(0.4, 0, 0.2, 1)',
  normal: '200ms cubic-bezier(0.4, 0, 0.2, 1)',
  slow: '300ms cubic-bezier(0.4, 0, 0.2, 1)',
  spring: '400ms cubic-bezier(0.34, 1.56, 0.64, 1)',
} as const;

// Typography scale
export const typography = {
  // Display
  displayLarge: { size: 32, weight: 800, lineHeight: 1.1, letterSpacing: -0.5 },
  displayMedium: { size: 24, weight: 700, lineHeight: 1.2, letterSpacing: -0.3 },
  displaySmall: { size: 20, weight: 700, lineHeight: 1.3, letterSpacing: -0.2 },

  // Headlines
  headlineLarge: { size: 18, weight: 700, lineHeight: 1.3, letterSpacing: -0.1 },
  headlineMedium: { size: 16, weight: 600, lineHeight: 1.4 },
  headlineSmall: { size: 14, weight: 600, lineHeight: 1.4 },

  // Body
  bodyLarge: { size: 16, weight: 400, lineHeight: 1.5 },
  bodyMedium: { size: 14, weight: 400, lineHeight: 1.5 },
  bodySmall: { size: 12, weight: 400, lineHeight: 1.5 },

  // Labels
  labelLarge: { size: 13, weight: 600, lineHeight: 1.4, letterSpacing: 0.1 },
  labelMedium: { size: 12, weight: 500, lineHeight: 1.4, letterSpacing: 0.2 },
  labelSmall: { size: 11, weight: 500, lineHeight: 1.4, letterSpacing: 0.3 },

  // Mono
  monoLarge: { size: 14, weight: 600, lineHeight: 1.4, fontFamily: 'monospace' },
  monoMedium: { size: 12, weight: 500, lineHeight: 1.4, fontFamily: 'monospace' },
  monoSmall: { size: 10, weight: 500, lineHeight: 1.4, fontFamily: 'monospace' },

  // Caption
  caption: { size: 10, weight: 400, lineHeight: 1.4, letterSpacing: 0.4 },
} as const;

// Z-index layers
export const zIndex = {
  base: 0,
  dropdown: 100,
  sticky: 200,
  modal: 400,
  popover: 500,
  tooltip: 600,
  toast: 700,
} as const;

// Breakpoints
export const breakpoints = {
  sm: 640,
  md: 768,
  lg: 1024,
  xl: 1280,
  '2xl': 1536,
} as const;

// Animation presets
export const animations = {
  // Micro-interactions
  buttonPress: 'scale(0.98)',
  buttonHover: 'translateY(-1px)',
  cardHover: 'translateY(-2px) scale(1.005)',

  // Entrance
  fadeIn: { opacity: 0, animate: { opacity: 1 }, transition: { duration: 0.2 } },
  slideUp: { y: 10, opacity: 0, animate: { y: 0, opacity: 1 }, transition: { duration: 0.3, ease: [0.34, 1.56, 0.64, 1] } },
  slideDown: { y: -10, opacity: 0, animate: { y: 0, opacity: 1 }, transition: { duration: 0.2 } },
  scaleIn: { scale: 0.95, opacity: 0, animate: { scale: 1, opacity: 1 }, transition: { duration: 0.2, ease: [0.34, 1.56, 0.64, 1] } },

  // Continuous
  pulse: { scale: [1, 1.02, 1], transition: { duration: 2, repeat: Infinity, ease: 'easeInOut' } },
  glowPulse: { boxShadow: ['0 0 12px', '0 0 24px', '0 0 12px'], transition: { duration: 2, repeat: Infinity, ease: 'easeInOut' } },
  spin: { rotate: 360, transition: { duration: 1, repeat: Infinity, ease: 'linear' } },
} as const;

// Gradient presets
export const gradients = {
  brand: 'linear-gradient(135deg, #CCFF00 0%, #22D3EE 100%)',
  brandReverse: 'linear-gradient(135deg, #22D3EE 0%, #CCFF00 100%)',
  brandRadial: 'radial-gradient(ellipse at center, rgba(204,255,0,0.15) 0%, transparent 70%)',
  surface: 'linear-gradient(180deg, rgba(255,255,255,0.02) 0%, rgba(0,0,0,0.1) 100%)',
  card: 'linear-gradient(180deg, rgba(255,255,255,0.03) 0%, rgba(0,0,0,0.2) 100%)',
  glow: 'linear-gradient(135deg, rgba(204,255,0,0.1) 0%, rgba(34,211,238,0.1) 50%, transparent 100%)',
  danger: 'linear-gradient(135deg, #EF4444 0%, #F97316 100%)',
  success: 'linear-gradient(135deg, #10B981 0%, #34D399 100%)',
  premium: 'linear-gradient(135deg, #0E1018 0%, #1A1D2E 50%, #0E1018 100%)',
  glass: 'linear-gradient(135deg, rgba(255,255,255,0.05) 0%, rgba(255,255,255,0.01) 100%)',
} as const;

export type PremiumColors = typeof premiumColors;
export type PremiumSpacing = typeof spacing;
export type PremiumRadius = typeof radius;
export type PremiumShadows = typeof shadows;
export type PremiumTransitions = typeof transitions;
export type PremiumTypography = typeof typography;
export type PremiumZIndex = typeof zIndex;
export type PremiumAnimations = typeof animations;
export type PremiumGradients = typeof gradients;

// Alias exports for backward compatibility
export const premiumGradients = gradients;
export const premiumShadows = shadows;
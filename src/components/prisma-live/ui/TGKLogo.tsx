import React from 'react';

interface TGKLogoProps {
  variant?: 'full' | 'icon' | 'wordmark' | 'badge';
  size?: 'xs' | 'sm' | 'md' | 'lg' | 'xl' | '2xl';
  className?: string;
  animated?: boolean;
}

const sizeMap = {
  xs: 16,
  sm: 24,
  md: 32,
  lg: 48,
  xl: 64,
  '2xl': 96,
};

// Brand colors - Professional streaming app palette
const BRAND = {
  primary: '#00E5FF',      // Cyan - live indicator
  secondary: '#CCFF00',    // Lime - accent
  accent: '#A855F7',       // Purple - premium
  dark: '#08090F',         // Near black
  card: '#11131E',         // Dark card
  border: '#1E2136',       // Subtle border
  text: '#F8FAFC',         // White text
  textMuted: '#94A3B8',    // Muted text
};

export function TGKLogo({
  variant = 'full',
  size = 'md',
  className = '',
  animated = false,
}: TGKLogoProps) {
  const logoSize = sizeMap[size];
  const iconSize = Math.round(logoSize * 0.55);

  const containerStyles: React.CSSProperties = {
    display: 'inline-flex',
    alignItems: 'center',
    gap: logoSize * 0.18,
    ...(animated && { animation: 'pulse-glow 3s ease-in-out infinite' }),
  };

  const iconStyles: React.CSSProperties = {
    width: iconSize,
    height: iconSize,
    flexShrink: 0,
  };

  const textStyles: React.CSSProperties = {
    fontSize: Math.round(logoSize * 0.42),
    fontWeight: 800,
    letterSpacing: '-0.03em',
    lineHeight: 1,
    background: `linear-gradient(135deg, ${BRAND.secondary} 0%, ${BRAND.primary} 50%, ${BRAND.accent} 100%)`,
    WebkitBackgroundClip: 'text',
    WebkitTextFillColor: 'transparent',
    backgroundClip: 'text',
    fontFamily: '"Inter", "SF Pro Display", -apple-system, BlinkMacSystemFont, sans-serif',
  };

  const badgeStyles: React.CSSProperties = {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    width: logoSize,
    height: logoSize,
    borderRadius: 12,
    background: `linear-gradient(135deg, rgba(204,255,0,0.12) 0%, rgba(0,229,255,0.12) 100%)`,
    border: `1px solid rgba(204,255,0,0.25)`,
    boxShadow: `0 0 20px rgba(204,255,0,0.1), inset 0 1px 0 rgba(255,255,255,0.03)`,
  };

  // Professional Streaming App Icon - "Live Signal" Brand Mark
  const Icon = () => (
    <svg
      viewBox="0 0 64 64"
      width={iconSize}
      height={iconSize}
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      style={iconStyles}
    >
      <defs>
        <linearGradient id="brandGradient" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor={BRAND.secondary} />
          <stop offset="40%" stopColor={BRAND.primary} />
          <stop offset="100%" stopColor={BRAND.accent} />
        </linearGradient>
        <linearGradient id="brandGradientReverse" x1="100%" y1="100%" x2="0%" y2="0%">
          <stop offset="0%" stopColor={BRAND.secondary} />
          <stop offset="40%" stopColor={BRAND.primary} />
          <stop offset="100%" stopColor={BRAND.accent} />
        </linearGradient>
        <filter id="iconGlow" x="-30%" y="-30%" width="160%" height="160%">
          <feGaussianBlur stdDeviation="2.5" result="blur" />
          <feMerge>
            <feMergeNode in="blur" />
            <feMergeNode in="SourceGraphic" />
          </feMerge>
        </filter>
        <filter id="innerGlow" x="-20%" y="-20%" width="140%" height="140%">
          <feGaussianBlur stdDeviation="1" result="blur" />
          <feMerge>
            <feMergeNode in="blur" />
            <feMergeNode in="SourceGraphic" />
          </feMerge>
        </filter>
      </defs>

      {/* Background rounded hexagon - streaming screen shape */}
      <rect
        x="4"
        y="4"
        width="56"
        height="56"
        rx="10"
        ry="10"
        fill="url(#brandGradient)"
        filter="url(#iconGlow)"
        opacity="0.95"
      />

      {/* Inner screen area */}
      <rect
        x="10"
        y="10"
        width="44"
        height="44"
        rx="6"
        ry="6"
        fill={BRAND.dark}
        filter="url(#innerGlow)"
      />

      {/* Live signal waves - the core brand symbol */}
      <g fill="none" stroke="url(#brandGradient)" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
        {/* Wave 1 - smallest */}
        <path d="M32 46 Q32 40 32 34" opacity="0.4" />
        {/* Wave 2 */}
        <path d="M26 46 Q26 36 32 30 Q38 36 38 46" opacity="0.6" />
        {/* Wave 3 - largest */}
        <path d="M20 46 Q20 30 32 22 Q44 30 44 46" opacity="0.85" />
      </g>

      {/* Center live dot - pulsing indicator */}
      <circle
        cx="32"
        cy="32"
        r="4"
        fill={BRAND.primary}
        opacity="1"
      >
        <animate
          attributeName="opacity"
          values="1;0.5;1"
          dur="1.5s"
          repeatCount="indefinite"
        />
        <animate
          attributeName="r"
          values="4;5;4"
          dur="1.5s"
          repeatCount="indefinite"
        />
      </circle>

      {/* Corner accent dots - 9:16 / 16:9 reference */}
      <circle cx="16" cy="16" r="1.5" fill={BRAND.secondary} opacity="0.6" />
      <circle cx="48" cy="16" r="1.5" fill={BRAND.primary} opacity="0.6" />
      <circle cx="16" cy="48" r="1.5" fill={BRAND.accent} opacity="0.6" />
      <circle cx="48" cy="48" r="1.5" fill={BRAND.secondary} opacity="0.6" />
    </svg>
  );

  if (variant === 'icon') {
    return (
      <span style={containerStyles} className={className}>
        <Icon />
      </span>
    );
  }

  if (variant === 'badge') {
    return (
      <span style={{ ...containerStyles, ...badgeStyles }} className={className}>
        <Icon />
      </span>
    );
  }

  if (variant === 'wordmark') {
    return (
      <span style={containerStyles} className={className}>
        <span style={textStyles}>TGK LIVE</span>
      </span>
    );
  }

  // Full variant - icon + wordmark
  return (
    <span style={containerStyles} className={className}>
      <Icon />
      <span style={textStyles}>TGK LIVE</span>
    </span>
  );
}

// CSS for animations (inject once)
if (typeof document !== 'undefined' && !document.getElementById('tgk-logo-styles')) {
  const style = document.createElement('style');
  style.id = 'tgk-logo-styles';
  style.textContent = `
    @keyframes pulse-glow {
      0%, 100% { filter: drop-shadow(0 0 8px rgba(0,229,255,0.4)); }
      50% { filter: drop-shadow(0 0 20px rgba(0,229,255,0.6)) drop-shadow(0 0 30px rgba(168,85,247,0.3)); }
    }
    @keyframes spin-slow {
      from { transform: rotate(0deg); }
      to { transform: rotate(360deg); }
    }
    .tgk-logo-spin { animation: spin-slow 20s linear infinite; }
    .tgk-logo-pulse { animation: pulse-glow 3s ease-in-out infinite; }
  `;
  document.head.appendChild(style);
}

export default TGKLogo;
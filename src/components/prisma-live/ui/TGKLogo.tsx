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
    background: 'linear-gradient(135deg, #CCFF00 0%, #22D3EE 50%, #A855F7 100%)',
    WebkitBackgroundClip: 'text',
    WebkitTextFillColor: 'transparent',
    backgroundClip: 'text',
    fontFamily: '"JetBrains Mono", "Fira Code", "Monaco", monospace',
  };

  const badgeStyles: React.CSSProperties = {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    width: logoSize,
    height: logoSize,
    borderRadius: 12,
    background: 'linear-gradient(135deg, rgba(204,255,0,0.15) 0%, rgba(34,211,238,0.15) 100%)',
    border: '1px solid rgba(204,255,0,0.3)',
    boxShadow: '0 0 20px rgba(204,255,0,0.15), inset 0 1px 0 rgba(255,255,255,0.05)',
  };

  // SVG Icon - Prism/TGK Brand Mark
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
        <linearGradient id="prismGradient" x1="0%" y1="0%" x2="100%" y2="100%">
          <stop offset="0%" stopColor="#CCFF00" />
          <stop offset="50%" stopColor="#22D3EE" />
          <stop offset="100%" stopColor="#A855F7" />
        </linearGradient>
        <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
          <feGaussianBlur stdDeviation="3" result="blur" />
          <feMerge>
            <feMergeNode in="blur" />
            <feMergeNode in="SourceGraphic" />
          </feMerge>
        </filter>
      </defs>

      {/* Outer prism shape */}
      <path
        d="M32 4 L56 18 L56 46 L32 60 L8 46 L8 18 Z"
        fill="url(#prismGradient)"
        filter="url(#glow)"
        opacity="0.95"
      />

      {/* Inner prism - lighter */}
      <path
        d="M32 10 L48 20 L48 44 L32 54 L16 44 L16 20 Z"
        fill="url(#prismGradient)"
        opacity="0.6"
      />

      {/* Center diamond - TGK core */}
      <path
        d="M32 24 L40 32 L32 40 L24 32 Z"
        fill="#08090F"
      />

      {/* Center dot - live indicator */}
      <circle
        cx="32"
        cy="32"
        r="3"
        fill="#CCFF00"
        opacity="0.9"
      />

      {/* Prism edges - subtle highlights */}
      <path
        d="M32 4 L32 60"
        stroke="rgba(255,255,255,0.15)"
        strokeWidth="0.5"
        strokeLinecap="round"
      />
      <path
        d="M8 18 L56 46"
        stroke="rgba(255,255,255,0.1)"
        strokeWidth="0.5"
        strokeLinecap="round"
      />
      <path
        d="M56 18 L8 46"
        stroke="rgba(255,255,255,0.1)"
        strokeWidth="0.5"
        strokeLinecap="round"
      />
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
        <span style={textStyles}>TGK STUDIO</span>
      </span>
    );
  }

  // Full variant - icon + wordmark
  return (
    <span style={containerStyles} className={className}>
      <Icon />
      <span style={textStyles}>TGK STUDIO</span>
    </span>
  );
}

// CSS for animations (inject once)
if (typeof document !== 'undefined' && !document.getElementById('tgk-logo-styles')) {
  const style = document.createElement('style');
  style.id = 'tgk-logo-styles';
  style.textContent = `
    @keyframes pulse-glow {
      0%, 100% { filter: drop-shadow(0 0 8px rgba(204,255,0,0.3)); }
      50% { filter: drop-shadow(0 0 20px rgba(204,255,0,0.5)) drop-shadow(0 0 30px rgba(34,211,238,0.3)); }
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
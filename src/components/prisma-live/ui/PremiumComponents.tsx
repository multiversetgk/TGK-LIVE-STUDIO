import React, { forwardRef, useState, useRef, useEffect } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import {
  premiumColors,
  premiumGradients,
  premiumShadows,
  transitions,
  typography,
  spacing,
  radius,
  animations,
  zIndex,
} from '../theme/premium';
import { TGKLogo } from './TGKLogo';

const style = (obj: React.CSSProperties) => obj;

// ============================================
// PREMIUM BUTTON
// ============================================

interface PremiumButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'ghost' | 'danger' | 'outline' | 'glass';
  size?: 'xs' | 'sm' | 'md' | 'lg' | 'xl';
  fullWidth?: boolean;
  loading?: boolean;
  iconLeft?: React.ReactNode;
  iconRight?: React.ReactNode;
  glow?: boolean;
}

export const PremiumButton = forwardRef<HTMLButtonElement, PremiumButtonProps>(
  (
    {
      children,
      variant = 'primary',
      size = 'md',
      fullWidth = false,
      loading = false,
      iconLeft,
      iconRight,
      glow = false,
      disabled,
      className = '',
      style: userStyle = {},
      onClick,
      ...props
    },
    ref
  ) => {
    const [isPressed, setIsPressed] = useState(false);
    const [isHovered, setIsHovered] = useState(false);

    const baseStyles: React.CSSProperties = {
      display: 'inline-flex',
      alignItems: 'center',
      justifyContent: 'center',
      gap: spacing.sm,
      fontWeight: 600,
      letterSpacing: '0.02em',
      border: 'none',
      cursor: disabled || loading ? 'not-allowed' : 'pointer',
      transition: `${transitions.fast}, box-shadow ${transitions.fast}, transform ${transitions.fast}`,
      width: fullWidth ? '100%' : 'auto',
      position: 'relative',
      overflow: 'hidden',
      opacity: disabled || loading ? 0.6 : 1,
      userSelect: 'none',
      ...userStyle,
    };

    const sizeStyles: Record<string, React.CSSProperties> = {
      xs: { padding: `${spacing.xs}px ${spacing.sm}px`, fontSize: typography.caption.size, borderRadius: radius.sm, minHeight: 28 },
      sm: { padding: `${spacing.xs}px ${spacing.md}px`, fontSize: typography.labelSmall.size, borderRadius: radius.md, minHeight: 32 },
      md: { padding: `${spacing.sm}px ${spacing.lg}px`, fontSize: typography.labelMedium.size, borderRadius: radius.md, minHeight: 40 },
      lg: { padding: `${spacing.md}px ${spacing.xl}px`, fontSize: typography.labelLarge.size, borderRadius: radius.lg, minHeight: 48 },
      xl: { padding: `${spacing.lg}px ${spacing['2xl']}px`, fontSize: typography.headlineSmall.size, borderRadius: radius.xl, minHeight: 56 },
    };

    const variantStyles: Record<string, React.CSSProperties> = {
      primary: { background: premiumGradients.brand, color: premiumColors.text.onBrand, boxShadow: glow ? premiumShadows.glowBrand : premiumShadows.card },
      secondary: { background: premiumColors.surface.overlay, color: premiumColors.text.primary, border: `1px solid ${premiumColors.surface.borderBright}`, boxShadow: premiumShadows.card },
      ghost: { background: 'transparent', color: premiumColors.text.secondary, boxShadow: 'none' },
      danger: { background: premiumGradients.danger, color: '#FFFFFF', boxShadow: glow ? premiumShadows.glowRed : premiumShadows.card },
      outline: { background: 'transparent', color: premiumColors.text.primary, border: `1px solid ${premiumColors.surface.border}`, boxShadow: 'none' },
      glass: { background: 'rgba(255,255,255,0.04)', color: premiumColors.text.primary, border: `1px solid ${premiumColors.surface.border}`, backdropFilter: 'blur(12px)', boxShadow: premiumShadows.inner },
    };

    const hoverStyles: React.CSSProperties = isHovered && !disabled && !loading
      ? {
          transform: variant === 'primary' ? 'translateY(-1px)' : 'translateY(-1px)',
          boxShadow: variant === 'primary'
            ? premiumShadows.glowBrandStrong
            : variant === 'danger'
              ? premiumShadows.glowRed
              : variantStyles[variant]?.boxShadow ? `${variantStyles[variant]!.boxShadow}, 0 4px 12px rgba(0,0,0,0.3)` : premiumShadows.cardHover,
        }
      : {};

    const pressStyles: React.CSSProperties = isPressed && !disabled && !loading
      ? { transform: 'scale(0.98)' }
      : {};

    const [ripples, setRipples] = useState<Array<{ x: number; y: number; key: number }>>([]);
    const rippleRef = useRef(0);

    const handleClick = (e: React.MouseEvent<HTMLButtonElement>) => {
      if (disabled || loading) return;
      const rect = e.currentTarget.getBoundingClientRect();
      const x = e.clientX - rect.left;
      const y = e.clientY - rect.top;
      setRipples(prev => [...prev, { x, y, key: rippleRef.current++ }]);
      if (onClick) onClick(e);
    };

    const handleMouseDown = () => setIsPressed(true);
    const handleMouseUp = () => setIsPressed(false);
    const handleMouseLeave = () => { setIsPressed(false); setIsHovered(false); };
    const handleMouseEnter = () => setIsHovered(true);

    return (
      <button
        ref={ref}
        {...props}
        disabled={disabled || loading}
        onClick={handleClick}
        onMouseDown={handleMouseDown}
        onMouseUp={handleMouseUp}
        onMouseLeave={handleMouseLeave}
        onMouseEnter={handleMouseEnter}
        style={{
          ...baseStyles,
          ...sizeStyles[size],
          ...variantStyles[variant],
          ...hoverStyles,
          ...pressStyles,
          ...userStyle,
        }}
        className={className}
      >
        <AnimatePresence>
          {ripples.map(ripple => (
            <motion.div
              key={ripple.key}
              initial={{ scale: 0, opacity: 0.4 }}
              animate={{ scale: 4, opacity: 0 }}
              transition={{ duration: 0.5, ease: 'easeOut' }}
              style={{
                position: 'absolute',
                width: 8,
                height: 8,
                borderRadius: '50%',
                background: variant === 'primary' ? 'rgba(0,0,0,0.15)' : 'currentColor',
                left: ripple.x,
                top: ripple.y,
                transformOrigin: 'center center',
                pointerEvents: 'none',
              }}
            />
          ))}
        </AnimatePresence>

        {loading && (
          <motion.span
            style={{
              display: 'inline-flex',
              marginRight: spacing.xs,
              animation: 'spin 1s linear infinite',
            }}
            animate={{ rotate: 360 }}
            transition={{ duration: 1, repeat: Infinity, ease: 'linear' }}
          >
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round">
              <circle cx="12" cy="12" r="10" strokeOpacity="0.25" />
              <path d="M12 2a10 10 0 0 1 10 10" strokeLinecap="round" />
            </svg>
          </motion.span>
        )}

        {iconLeft && !loading && <span style={{ display: 'inline-flex' }}>{iconLeft}</span>}
        <span style={{ whiteSpace: 'nowrap' }}>{children}</span>
        {iconRight && !loading && <span style={{ display: 'inline-flex', marginLeft: spacing.xs }}>{iconRight}</span>}
      </button>
    );
  }
);

PremiumButton.displayName = 'PremiumButton';

// ============================================
// PREMIUM CARD
// ============================================

interface PremiumCardProps extends React.HTMLAttributes<HTMLDivElement> {
  variant?: 'default' | 'elevated' | 'glass' | 'bordered' | 'premium';
  padding?: 'none' | 'sm' | 'md' | 'lg' | 'xl';
  hoverable?: boolean;
  clickable?: boolean;
  glow?: boolean;
  gradient?: boolean;
}

export const PremiumCard = forwardRef<HTMLDivElement, PremiumCardProps>(
  (
    {
      children,
      variant = 'default',
      padding = 'md',
      hoverable = false,
      clickable = false,
      glow = false,
      gradient = false,
      className = '',
      style: userStyle = {},
      onClick,
      ...props
    },
    ref
  ) => {
    const [isHovered, setIsHovered] = useState(false);

    const paddingMap = {
      none: 0,
      sm: spacing.sm,
      md: spacing.md,
      lg: spacing.lg,
      xl: spacing.xl,
    };

    const variantStyles: Record<string, React.CSSProperties> = {
      default: {
        background: premiumGradients.surface,
        border: `1px solid ${premiumColors.surface.border}`,
        boxShadow: premiumShadows.card,
      },
      elevated: {
        background: premiumGradients.premium,
        border: `1px solid ${premiumColors.surface.borderBright}`,
        boxShadow: premiumShadows.cardHover,
      },
      glass: {
        background: 'rgba(255,255,255,0.03)',
        border: `1px solid ${premiumColors.surface.border}`,
        backdropFilter: 'blur(16px)',
        boxShadow: premiumShadows.inner,
      },
      bordered: {
        background: premiumColors.surface.elevated,
        border: `1px solid ${premiumColors.surface.border}`,
        boxShadow: 'none',
      },
      premium: {
        background: premiumGradients.card,
        border: `1px solid ${premiumColors.surface.border}`,
        boxShadow: premiumShadows.cardHover,
      },
    };

    const hoverStyles: React.CSSProperties = hoverable && isHovered
      ? {
          transform: 'translateY(-2px)',
          boxShadow: premiumShadows.cardHover,
        }
      : {};

    const clickStyles: React.CSSProperties = clickable
      ? {
          cursor: 'pointer',
          userSelect: 'none',
        }
      : {};

    return (
      <div
        ref={ref}
        {...props}
        onClick={onClick}
        onMouseEnter={() => setIsHovered(true)}
        onMouseLeave={() => setIsHovered(false)}
        style={{
          borderRadius: radius.xl,
          padding: paddingMap[padding],
          transition: `all ${transitions.normal}`,
          ...variantStyles[variant],
          ...hoverStyles,
          ...clickStyles,
          ...userStyle,
        }}
        className={className}
      >
        {gradient && (
          <div
            style={{
              position: 'absolute',
              inset: 0,
              borderRadius: radius.xl,
              background: premiumGradients.glow,
              opacity: 0.5,
              pointerEvents: 'none',
            }}
          />
        )}
        {children}
      </div>
    );
  }
);

PremiumCard.displayName = 'PremiumCard';

// ============================================
// PREMIUM INPUT
// ============================================

interface PremiumInputProps extends React.InputHTMLAttributes<HTMLInputElement> {
  label?: string;
  hint?: string;
  error?: string;
  iconLeft?: React.ReactNode;
  iconRight?: React.ReactNode;
  variant?: 'default' | 'filled' | 'outline';
}

export const PremiumInput = forwardRef<HTMLInputElement, PremiumInputProps>(
  (
    {
      label,
      hint,
      error,
      iconLeft,
      iconRight,
      variant = 'default',
      className = '',
      style: userStyle = {},
      id,
      ...props
    },
    ref
  ) => {
    const [isFocused, setIsFocused] = useState(false);
    const [hasValue, setHasValue] = useState(false);
    const inputId = id || `input-${Math.random().toString(36).slice(2, 9)}`;

    const variantStyles: Record<string, React.CSSProperties> = {
      default: {
        background: premiumColors.surface.overlay,
        border: `1px solid ${premiumColors.surface.border}`,
      },
      filled: {
        background: premiumColors.surface.elevated,
        border: 'none',
      },
      outline: {
        background: 'transparent',
        border: `1px solid ${premiumColors.surface.border}`,
      },
    };

    const focusStyles: React.CSSProperties = isFocused
      ? {
          borderColor: premiumColors.brand.primary,
          boxShadow: `0 0 0 3px ${premiumColors.glow.brand}`,
        }
      : {};

    const errorStyles: React.CSSProperties = error
      ? { borderColor: premiumColors.semantic.danger }
      : {};

    return (
      <div style={{ display: 'flex', flexDirection: 'column', gap: spacing.xs, width: '100%', ...userStyle }} className={className}>
        {label && (
          <label
            htmlFor={inputId}
            style={{
              ...typography.labelMedium,
              color: isFocused ? premiumColors.brand.primary : error ? premiumColors.semantic.danger : premiumColors.text.secondary,
            }}
          >
            {label}
          </label>
        )}

        <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
          {iconLeft && (
            <span style={{ position: 'absolute', left: spacing.md, color: premiumColors.text.muted, pointerEvents: 'none', zIndex: 1 }}>
              {iconLeft}
            </span>
          )}

          <input
            ref={ref}
            id={inputId}
            {...props}
            onFocus={() => { setIsFocused(true); setHasValue(true); props.onFocus?.(props as any); }}
            onBlur={() => { setIsFocused(false); props.onBlur?.(props as any); }}
            onChange={(e) => { setHasValue(!!e.target.value); props.onChange?.(e); }}
            style={{
              flex: 1,
              width: '100%',
              padding: iconLeft ? `${spacing.sm}px ${spacing.md}px ${spacing.sm}px ${spacing.lg + 20}px` : `${spacing.sm}px ${spacing.lg}px`,
              fontSize: typography.bodyMedium.size,
              fontFamily: 'inherit',
              color: premiumColors.text.primary,
              background: 'transparent',
              border: 'none',
              outline: 'none',
              fontWeight: 400,
              letterSpacing: '0.01em',
              caretColor: premiumColors.brand.primary,
              ...props.style,
            }}
          />

          {iconRight && (
            <span style={{ position: 'absolute', right: spacing.md, color: premiumColors.text.muted, pointerEvents: 'none', zIndex: 1 }}>
              {iconRight}
            </span>
          )}

          {hasValue && !props.readOnly && !props.disabled && (
            <button
              type="button"
              onClick={(e) => { e.preventDefault(); props.onChange?.({ target: { value: '' } } as any); (ref.current as HTMLInputElement).value = ''; }}
              style={{
                position: 'absolute',
                right: spacing.md,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                width: 20,
                height: 20,
                borderRadius: radius.full,
                background: premiumColors.surface.interactive,
                border: 'none',
                color: premiumColors.text.muted,
                cursor: 'pointer',
                transition: `all ${transitions.fast}`,
              }}
            >
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <line x1="18" y1="6" x2="6" y2="18" />
                <line x1="6" y1="6" x2="18" y2="18" />
              </svg>
            </button>
          )}
        </div>

        {(error || hint) && (
          <span style={{
            ...typography.caption,
            color: error ? premiumColors.semantic.danger : premiumColors.text.muted,
            marginLeft: spacing.xs,
            transition: `all ${transitions.fast}`,
          }}>
            {error || hint}
          </span>
        )}
      </div>
    );
  }
);

PremiumInput.displayName = 'PremiumInput';

// ============================================
// PREMIUM SLIDER
// ============================================

interface PremiumSliderProps {
  value: number;
  min?: number;
  max?: number;
  step?: number;
  label?: string;
  valueLabel?: string;
  unit?: string;
  onChange: (value: number) => void;
  variant?: 'default' | 'premium';
  disabled?: boolean;
  marks?: Array<{ value: number; label: string }>;
}

export function PremiumSlider({
  value,
  min = 0,
  max = 100,
  step = 1,
  label,
  valueLabel,
  unit = '',
  onChange,
  variant = 'default',
  disabled = false,
  marks = [],
}: PremiumSliderProps) {
  const [isDragging, setIsDragging] = useState(false);
  const trackRef = useRef<HTMLDivElement>(null);
  const thumbRef = useRef<HTMLDivElement>(null);

  const percentage = ((value - min) / (max - min)) * 100;

  const handleMouseDown = (e: React.MouseEvent) => {
    if (disabled) return;
    setIsDragging(true);
    updateValue(e.clientX);
  };

  const handleMouseMove = (e: MouseEvent) => {
    if (!isDragging || !trackRef.current) return;
    updateValue(e.clientX);
  };

  const handleMouseUp = () => setIsDragging(false);

  const updateValue = (clientX: number) => {
    if (!trackRef.current) return;
    const rect = trackRef.current.getBoundingClientRect();
    const pct = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
    const newValue = Math.round((min + pct * (max - min)) / step) * step;
    onChange(Math.max(min, Math.min(max, newValue)));
  };

  useEffect(() => {
    if (isDragging) {
      window.addEventListener('mousemove', handleMouseMove);
      window.addEventListener('mouseup', handleMouseUp);
    }
    return () => {
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
    };
  }, [isDragging]);

  const trackStyles: React.CSSProperties = {
    position: 'relative',
    width: '100%',
    height: 4,
    borderRadius: radius.full,
    background: premiumColors.surface.border,
    cursor: disabled ? 'not-allowed' : 'pointer',
    overflow: 'visible',
  };

  const fillStyles: React.CSSProperties = {
    position: 'absolute',
    left: 0,
    top: 0,
    height: '100%',
    width: `${percentage}%`,
    borderRadius: radius.full,
    background: premiumGradients.brand,
    boxShadow: premiumShadows.glowBrand,
    transition: `width ${transitions.fast}`,
  };

  const thumbStyles: React.CSSProperties = {
    position: 'absolute',
    left: `calc(${percentage}% - 10px)`,
    top: '50%',
    transform: 'translateY(-50%)',
    width: 20,
    height: 20,
    borderRadius: radius.full,
    background: premiumColors.brand.primary,
    boxShadow: `0 0 0 4px ${premiumColors.surface.base}, 0 2px 8px rgba(0,0,0,0.3), ${premiumShadows.glowBrand}`,
    cursor: disabled ? 'not-allowed' : 'grab',
    transition: `transform ${transitions.fast}, box-shadow ${transitions.fast}`,
    zIndex: 2,
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
  };

  const handleMouseDown = (e: React.MouseEvent) => {
    if (disabled) return;
    setIsDragging(true);
    updateValue(e.clientX);
  };

  const handleMouseMove = (e: MouseEvent) => {
    if (!isDragging || !trackRef.current) return;
    updateValue(e.clientX);
  };

  const handleMouseUp = () => setIsDragging(false);

  const updateValue = (clientX: number) => {
    if (!trackRef.current) return;
    const rect = trackRef.current.getBoundingClientRect();
    const pct = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
    const newValue = Math.round((min + pct * (max - min)) / step) * step;
    onChange(Math.max(min, Math.min(max, newValue)));
  };

  useEffect(() => {
    if (isDragging) {
      window.addEventListener('mousemove', handleMouseMove);
      window.addEventListener('mouseup', handleMouseUp);
    }
    return () => {
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
    };
  }, [isDragging]);

  const trackStyles: React.CSSProperties = {
    position: 'relative',
    width: '100%',
    height: 4,
    borderRadius: radius.full,
    background: premiumColors.surface.border,
    cursor: disabled ? 'not-allowed' : 'pointer',
    overflow: 'visible',
  };

  const fillStyles: React.CSSProperties = {
    position: 'absolute',
    left: 0,
    top: 0,
    height: '100%',
    width: `${percentage}%`,
    borderRadius: radius.full,
    background: premiumGradients.brand,
    boxShadow: premiumShadows.glowBrand,
    transition: `width ${transitions.fast}`,
  };

  const thumbStyles: React.CSSProperties = {
    position: 'absolute',
    left: `calc(${percentage}% - 10px)`,
    top: '50%',
    transform: 'translateY(-50%)',
    width: 20,
    height: 20,
    borderRadius: radius.full,
    background: premiumColors.brand.primary,
    boxShadow: `0 0 0 4px ${premiumColors.surface.base}, 0 2px 8px rgba(0,0,0,0.3), ${premiumShadows.glowBrand}`,
    cursor: disabled ? 'not-allowed' : 'grab',
    transition: `transform ${transitions.fast}, box-shadow ${transitions.fast}`,
    zIndex: 2,
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
  };

  return (
    <div style={{ width: '100%', ...(disabled ? { opacity: 0.5 } : {}) }}>
      {(label || valueLabel !== undefined) && (
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', marginBottom: spacing.xs }}>
          {label && <span style={{ ...typography.labelMedium, color: premiumColors.text.secondary }}>{label}</span>}
          {valueLabel !== undefined && (
            <span style={{ ...typography.monoMedium, color: premiumColors.brand.primary }}>
              {valueLabel} {unit}
            </span>
          )}
        </div>
      )}

      <div
        ref={trackRef}
        style={trackStyles}
        onMouseDown={handleMouseDown}
        onTouchStart={(e) => handleMouseDown(e as any)}
      >
        <div style={fillStyles} />
        <div
          ref={thumbRef}
          style={{
            ...thumbStyles,
            transform: `translateY(-50%) ${isDragging ? 'scale(1.15)' : ''}`,
            boxShadow: isDragging
              ? `0 0 0 4px ${premiumColors.surface.base}, 0 4px 16px rgba(0,0,0,0.4), ${premiumShadows.glowBrandStrong}`
              : thumbStyles.boxShadow,
          }}
        >
          {marks.length > 0 && (
            <span style={{ fontSize: 7, color: premiumColors.surface.base, fontWeight: 700 }}>
              {value}
            </span>
          )}
        </div>
        {marks.length > 0 && (
          <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: spacing.xs, pointerEvents: 'none' }}>
            {marks.map((mark, i) => (
              <span key={i} style={{ ...typography.caption, color: premiumColors.text.muted, position: 'relative', left: i === 0 ? 0 : i === marks.length - 1 ? -20 : -10 }}>
                {mark.label}
              </span>
            ))}
          </div>
        )}
      </div>
    );

// ============================================
// PREMIUM TOGGLE
// ============================================

interface PremiumToggleProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: string;
  description?: string;
  size?: 'sm' | 'md' | 'lg';
  disabled?: boolean;
}

export function PremiumToggle({ checked, onChange, label, description, size = 'md', disabled = false }: PremiumToggleProps) {
  const sizeMap = {
    sm: { track: { width: 36, height: 20 }, thumb: 16, gap: 8 },
    md: { track: { width: 48, height: 26 }, thumb: 20, gap: 10 },
    lg: { track: { width: 56, height: 30 }, thumb: 24, gap: 12 },
  };
  const s = sizeMap[size];

  const trackStyles: React.CSSProperties = {
    width: s.track.width,
    height: s.track.height,
    borderRadius: radius.full,
    background: checked ? premiumGradients.brand : premiumColors.surface.border,
    boxShadow: checked ? premiumShadows.glowBrand : 'inset 0 2px 4px rgba(0,0,0,0.3)',
    transition: `all ${transitions.fast}`,
    position: 'relative',
    display: 'flex',
    alignItems: 'center',
    padding: 3,
    cursor: disabled ? 'not-allowed' : 'pointer',
    opacity: disabled ? 0.5 : 1,
  };

  const thumbStyles: React.CSSProperties = {
    width: s.thumb,
    height: s.thumb,
    borderRadius: radius.full,
    background: '#FFFFFF',
    boxShadow: '0 2px 6px rgba(0,0,0,0.3), 0 1px 2px rgba(0,0,0,0.2)',
    transform: checked ? `translateX(${s.track.width - s.thumb - 6}px)` : 'translateX(0)',
    transition: `transform ${transitions.spring}, box-shadow ${transitions.fast}`,
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 1,
  };

  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: s.gap, opacity: disabled ? 0.6 : 1 }}>
      <div
        style={trackStyles}
        onClick={() => !disabled && onChange(!checked)}
        role="switch"
        aria-checked={checked}
        aria-disabled={disabled}
      >
        <motion.div
          style={thumbStyles}
          animate={{ x: checked ? s.track.width - s.thumb - 6 : 0 }}
          transition={{ type: 'spring', stiffness: 400, damping: 25 }}
        >
          {checked && <span style={{ color: premiumColors.brand.primary, fontSize: s.thumb * 0.6, fontWeight: 800 }}>✓</span>}
        </motion.div>
      </div>
      {(label || description) && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
          {label && <span style={{ ...typography.labelMedium, color: premiumColors.text.primary }}>{label}</span>}
          {description && <span style={{ ...typography.caption, color: premiumColors.text.muted }}>{description}</span>}
        </div>
      )}
    </div>
  );
}

// ============================================
// PREMIUM TAB BAR
// ============================================

interface PremiumTabBarProps {
  tabs: Array<{ id: string; label: string; icon?: React.ReactNode; count?: number }>;
  activeTab: string;
  onChange: (id: string) => void;
  variant?: 'default' | 'pills' | 'underline' | 'glass';
}

export function PremiumTabBar({ tabs, activeTab, onChange, variant = 'default' }: PremiumTabBarProps) {
  const containerStyles: Record<string, React.CSSProperties> = {
    default: {
      display: 'flex',
      gap: spacing.xs,
      background: premiumColors.surface.overlay,
      padding: spacing.xs,
      borderRadius: radius.xl,
      border: `1px solid ${premiumColors.surface.border}`,
    },
    pills: {
      display: 'flex',
      gap: spacing.xs,
    },
    underline: {
      display: 'flex',
      gap: spacing.lg,
      borderBottom: `1px solid ${premiumColors.surface.border}`,
      paddingBottom: spacing.xs,
    },
    glass: {
      display: 'flex',
      gap: spacing.xs,
      background: 'rgba(255,255,255,0.03)',
      padding: spacing.xs,
      borderRadius: radius.xl,
      border: `1px solid ${premiumColors.surface.border}`,
      backdropFilter: 'blur(12px)',
    },
  };

  const tabStyles = (tabId: string) => {
    const isActive = activeTab === tabId;
    const base: React.CSSProperties = {
      padding: `${spacing.sm}px ${spacing.md}px`,
      fontSize: typography.labelMedium.size,
      fontWeight: isActive ? 700 : 500,
      letterSpacing: '0.02em',
      border: 'none',
      background: 'transparent',
      color: isActive ? premiumColors.text.primary : premiumColors.text.muted,
      cursor: 'pointer',
      transition: `all ${transitions.fast}`,
      display: 'inline-flex',
      alignItems: 'center',
      gap: spacing.xs,
      borderRadius: variant === 'underline' ? 0 : radius.md,
      position: 'relative',
    };

    if (variant === 'underline') {
      return {
        ...base,
        paddingBottom: spacing.sm,
        borderBottom: isActive ? `2px solid ${premiumColors.brand.primary}` : '2px solid transparent',
        marginBottom: -1,
        color: isActive ? premiumColors.brand.primary : premiumColors.text.muted,
      };
    }

    if (isActive) {
      return {
        ...base,
        background: premiumGradients.brand,
        color: premiumColors.text.onBrand,
        boxShadow: premiumShadows.glowBrand,
      };
    }

    return base;
  };

  return (
    <div style={containerStyles[variant]} role="tablist">
      {tabs.map((tab) => (
        <button
          key={tab.id}
          role="tab"
          aria-selected={activeTab === tab.id}
          onClick={() => onChange(tab.id)}
          style={tabStyles(tab.id)}
        >
          {tab.icon && <span style={{ display: 'inline-flex' }}>{tab.icon}</span>}
          <span>{tab.label}</span>
          {tab.count !== undefined && (
            <span
              style={{
                ...typography.caption,
                background: activeTab === tab.id ? 'rgba(0,0,0,0.2)' : premiumColors.surface.border,
                color: activeTab === tab.id ? premiumColors.text.onBrand : premiumColors.text.muted,
                padding: `${2}px ${6}px`,
                borderRadius: radius.full,
                minWidth: 20,
                textAlign: 'center',
              }}
            >
              {tab.count}
            </span>
          )}
        </button>
      ))}
    </div>
  );
}

// ============================================
// PREMIUM BADGE
// ============================================

interface PremiumBadgeProps {
  children: React.ReactNode;
  variant?: 'default' | 'success' | 'warning' | 'danger' | 'info' | 'brand' | 'live';
  size?: 'sm' | 'md' | 'lg';
  dot?: boolean;
  pulse?: boolean;
  className?: string;
}

export function PremiumBadge({
  children,
  variant = 'default',
  size = 'md',
  dot = false,
  pulse = false,
  className = '',
}: PremiumBadgeProps) {
  const sizeMap = {
    sm: { padding: `${2}px ${6}px`, fontSize: typography.caption.size, borderRadius: radius.sm, dotSize: 6 },
    md: { padding: `${3}px ${8}px`, fontSize: typography.caption.size, borderRadius: radius.md, dotSize: 8 },
    lg: { padding: `${4}px ${10}px`, fontSize: typography.labelSmall.size, borderRadius: radius.md, dotSize: 10 },
  };
  const s = sizeMap[size];

  const variantStyles: Record<string, React.CSSProperties> = {
    default: { background: premiumColors.surface.overlay, color: premiumColors.text.secondary, border: `1px solid ${premiumColors.surface.border}` },
    success: { background: 'rgba(16,185,129,0.15)', color: premiumColors.semantic.success, border: `1px solid rgba(16,185,129,0.3)` },
    warning: { background: 'rgba(245,158,11,0.15)', color: premiumColors.semantic.warning, border: `1px solid rgba(245,158,11,0.3)` },
    danger: { background: 'rgba(239,68,68,0.15)', color: premiumColors.semantic.danger, border: `1px solid rgba(239,68,68,0.3)` },
    info: { background: 'rgba(59,130,246,0.15)', color: premiumColors.semantic.info, border: `1px solid rgba(59,130,246,0.3)` },
    brand: { background: premiumGradients.brand, color: premiumColors.text.onBrand, border: 'none' },
    live: { background: 'rgba(239,68,68,0.15)', color: premiumColors.semantic.danger, border: `1px solid rgba(239,68,68,0.3)` },
  };

  return (
    <span
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: spacing.xs,
        padding: s.padding,
        borderRadius: s.borderRadius,
        fontSize: s.fontSize,
        fontWeight: 600,
        letterSpacing: '0.03em',
        ...variantStyles[variant],
        border: variantStyles[variant].border,
      }}
      className={className}
    >
      {(dot || variant === 'live') && (
        <motion.span
          style={{
            width: s.dotSize,
            height: s.dotSize,
            borderRadius: radius.full,
            background: variant === 'live' || variant === 'danger' ? premiumColors.semantic.danger :
              variant === 'success' ? premiumColors.semantic.success :
              variant === 'brand' ? premiumColors.text.onBrand : premiumColors.text.primary,
            boxShadow: pulse ? (variant === 'live' ? premiumShadows.glowRed : premiumShadows.glowBrand) : 'none',
          }}
          animate={pulse ? { scale: [1, 1.3, 1], opacity: [1, 0.5, 1] } : {}}
          transition={{ duration: pulse ? 1.5 : 0, repeat: pulse ? Infinity : 0, ease: 'easeInOut' }}
        />
      )}
      {children}
    </span>
  );
}

// ============================================
// PREMIUM METRIC CARD
// ============================================

interface PremiumMetricCardProps {
  icon: React.ReactNode;
  label: string;
  value: string | number;
  unit?: string;
  trend?: { value: number; label: string } | null;
  variant?: 'default' | 'highlight';
}

export function PremiumMetricCard({ icon, label, value, unit, trend, variant = 'default' }: PremiumMetricCardProps) {
  return (
    <PremiumCard variant={variant === 'highlight' ? 'premium' : 'elevated'} padding="lg">
      <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', gap: spacing.md }}>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: spacing.sm, marginBottom: spacing.xs }}>
            <span style={{ display: 'inline-flex', color: premiumColors.brand.primary }}>{icon}</span>
            <span style={{ ...typography.labelMedium, color: premiumColors.text.secondary, textTransform: 'uppercase', letterSpacing: '0.05em' }}>{label}</span>
          </div>
          <div style={{ display: 'flex', alignItems: 'baseline', gap: spacing.xs }}>
            <span style={{ ...typography.displaySmall, color: premiumColors.text.primary, fontWeight: 800 }}>{value}</span>
            {unit && <span style={{ ...typography.labelMedium, color: premiumColors.text.muted }}>{unit}</span>}
          </div>
          {trend && (
            <div style={{ display: 'flex', alignItems: 'center', gap: spacing.xs, marginTop: spacing.xs }}>
              <span style={{ ...typography.labelSmall, color: trend.value >= 0 ? premiumColors.semantic.success : premiumColors.semantic.danger, fontWeight: 600 }}>
                {trend.value >= 0 ? '+' : ''}{trend.value}%
              </span>
              <span style={{ ...typography.caption, color: premiumColors.text.muted }}>{trend.label}</span>
            </div>
          )}
        </div>
      </div>
    </PremiumCard>
  );
}

// ============================================
// PREMIUM SECTION HEADER
// ============================================

interface PremiumSectionHeaderProps {
  title: string;
  subtitle?: string;
  icon?: React.ReactNode;
  action?: React.ReactNode;
  divider?: boolean;
}

export function PremiumSectionHeader({ title, subtitle, icon, action, divider = true }: PremiumSectionHeaderProps) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: spacing.md, marginBottom: divider ? spacing.lg : spacing.md, paddingBottom: divider ? spacing.md : 0, borderBottom: divider ? `1px solid ${premiumColors.surface.border}` : 'none' }}>
      <div style={{ display: 'flex', alignItems: 'baseline', gap: spacing.sm }}>
        {icon && <span style={{ display: 'inline-flex', color: premiumColors.brand.primary }}>{icon}</span>}
        <div>
          <h2 style={{ ...typography.headlineMedium, color: premiumColors.text.primary, margin: 0 }}>{title}</h2>
          {subtitle && <p style={{ ...typography.bodySmall, color: premiumColors.text.muted, margin: 0 }}>{subtitle}</p>}
        </div>
      </div>
      {action && <div style={{ display: 'flex', alignItems: 'center', gap: spacing.sm }}>{action}</div>}
    </div>
  );
}

// ============================================
// PREMIUM EMPTY STATE
// ============================================

interface PremiumEmptyStateProps {
  icon: React.ReactNode;
  title: string;
  description: string;
  action?: React.ReactNode;
  illustration?: React.ReactNode;
}

export function PremiumEmptyState({ icon, title, description, action, illustration }: PremiumEmptyStateProps) {
  return (
    <PremiumCard variant="glass" padding="xl" style={{ textAlign: 'center', minHeight: 300, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
      <div style={{ marginBottom: spacing.lg }}>
        {illustration || (
          <div style={{ display: 'inline-flex', alignItems: 'center', justifyContent: 'center', width: 80, height: 80, borderRadius: radius.full, background: premiumGradients.brand, boxShadow: premiumShadows.glowBrand }}>
            {icon}
          </div>
        )}
      </div>
      <h3 style={{ ...typography.headlineMedium, color: premiumColors.text.primary, marginBottom: spacing.xs }}>{title}</h3>
      <p style={{ ...typography.bodyMedium, color: premiumColors.text.muted, maxWidth: 320, marginBottom: spacing.lg }}>{description}</p>
      {action && <div>{action}</div>}
    </PremiumCard>
  );
}

// ============================================
// PREMIUM TOOLTIP
// ============================================

interface PremiumTooltipProps {
  children: React.ReactElement;
  content: React.ReactNode;
  position?: 'top' | 'bottom' | 'left' | 'right';
  delay?: number;
}

export function PremiumTooltip({ children, content, position = 'top', delay = 200 }: PremiumTooltipProps) {
  const [visible, setVisible] = useState(false);
  const timeoutRef = useRef<NodeJS.Timeout>();

  const show = () => { timeoutRef.current = setTimeout(() => setVisible(true), delay); };
  const hide = () => { clearTimeout(timeoutRef.current); setVisible(false); };

  const positionStyles: Record<string, React.CSSProperties> = {
    top: { bottom: '100%', left: '50%', transform: 'translateX(-50%) translateY(-8px)' },
    bottom: { top: '100%', left: '50%', transform: 'translateX(-50%) translateY(8px)' },
    left: { right: '100%', top: '50%', transform: 'translateY(-50%) translateX(-8px)' },
    right: { left: '100%', top: '50%', transform: 'translateY(-50%) translateX(8px)' },
  };

  const arrowStyles: Record<string, React.CSSProperties> = {
    top: { bottom: -4, left: '50%', transform: 'translateX(-50%) rotate(45deg)' },
    bottom: { top: -4, left: '50%', transform: 'translateX(-50%) rotate(45deg)' },
    left: { right: -4, top: '50%', transform: 'translateY(-50%) rotate(45deg)' },
    right: { left: -4, top: '50%', transform: 'translateY(-50%) rotate(45deg)' },
  };

  return (
    <div style={{ position: 'relative', display: 'inline-flex' }} onMouseEnter={show} onMouseLeave={hide} onFocus={show} onBlur={hide}>
      {children}
      <AnimatePresence>
        {visible && (
          <motion.div
            initial={{ opacity: 0, scale: 0.95, y: position === 'top' ? 8 : position === 'bottom' ? -8 : 0, x: position === 'left' ? 8 : position === 'right' ? -8 : 0 }}
            animate={{ opacity: 1, scale: 1, y: 0, x: 0 }}
            exit={{ opacity: 0, scale: 0.95 }}
            transition={{ duration: 0.15, ease: 'easeOut' }}
            style={{
              position: 'absolute',
              zIndex: zIndex.tooltip,
              ...positionStyles[position],
              pointerEvents: 'none',
            }}
          >
            <PremiumCard variant="premium" padding="sm" style={{ whiteSpace: 'nowrap', maxWidth: 280 }}>
              {content}
            </PremiumCard>
            <div
              style={{
                position: 'absolute',
                width: 8,
                height: 8,
                background: premiumGradients.premium,
                border: `1px solid ${premiumColors.surface.border}`,
                transform: 'rotate(45deg)',
                ...arrowStyles[position],
              }}
            />
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}

// ============================================
// PREMIUM DROPDOWN
// ============================================

interface PremiumDropdownProps {
  trigger: React.ReactElement;
  items: Array<{ label: string; icon?: React.ReactNode; onClick: () => void; disabled?: boolean; danger?: boolean; divider?: boolean }>;
  align?: 'left' | 'right';
}

export function PremiumDropdown({ trigger, items, align = 'right' }: PremiumDropdownProps) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => { if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false); };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  return (
    <div ref={ref} style={{ position: 'relative', display: 'inline-flex' }}>
      {React.cloneElement(trigger, { onClick: () => setOpen(!open) })}
      <AnimatePresence>
        {open && (
          <motion.div
            initial={{ opacity: 0, scale: 0.95, y: -8 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.95, y: -8 }}
            transition={{ duration: 0.15, ease: 'easeOut' }}
            style={{
              position: 'absolute',
              top: '100%',
              [align]: 0,
              marginTop: spacing.xs,
              zIndex: zIndex.dropdown,
              minWidth: 200,
            }}
          >
            <PremiumCard variant="elevated" padding="xs" style={{ overflow: 'hidden' }}>
              {items.map((item, i) => (
                <React.Fragment key={i}>
                  {item.divider && i > 0 && <div style={{ height: 1, background: premiumColors.surface.border, margin: `${spacing.xs}px 0` }} />}
                  {!item.divider && (
                    <button
                      onClick={() => { item.onClick(); setOpen(false); }}
                      disabled={item.disabled}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: spacing.sm,
                        width: '100%',
                        padding: `${spacing.sm}px ${spacing.md}px`,
                        border: 'none',
                        background: 'transparent',
                        color: item.danger ? premiumColors.semantic.danger : premiumColors.text.primary,
                        fontSize: typography.bodyMedium.size,
                        fontWeight: 500,
                        textAlign: 'left',
                        cursor: item.disabled ? 'not-allowed' : 'pointer',
                        borderRadius: radius.md,
                        transition: `all ${transitions.fast}`,
                        opacity: item.disabled ? 0.4 : 1,
                      }}
                      onMouseEnter={(e) => e.currentTarget.style.background = premiumColors.surface.interactive}
                      onMouseLeave={(e) => e.currentTarget.style.background = 'transparent'}
                    >
                      {item.icon && <span style={{ display: 'inline-flex', color: item.danger ? premiumColors.semantic.danger : premiumColors.text.muted }}>{item.icon}</span>}
                      <span>{item.label}</span>
                    </button>
                  )}
                </React.Fragment>
              ))}
            </PremiumCard>
          </motion.div>
        )}
      </AnimatePresence>
    </div>
  );
}

// ============================================
// PREMIUM PROGRESS RING
// ============================================

interface PremiumProgressRingProps {
  progress: number;
  size?: number;
  strokeWidth?: number;
  showValue?: boolean;
  variant?: 'default' | 'brand' | 'success' | 'danger';
  animated?: boolean;
}

export function PremiumProgressRing({ progress = 0, size = 64, strokeWidth = 4, showValue = true, variant = 'default', animated = true }: PremiumProgressRingProps) {
  const circumference = 2 * Math.PI * (size / 2 - strokeWidth);
  const offset = circumference * (1 - Math.max(0, Math.min(1, progress)));

  const variantColors = {
    default: premiumColors.brand.primary,
    brand: premiumColors.brand.primary,
    success: premiumColors.semantic.success,
    danger: premiumColors.semantic.danger,
  };
  const color = variantColors[variant];

  return (
    <div style={{ position: 'relative', width: size, height: size }}>
      <svg width={size} height={size} style={{ transform: 'rotate(-90deg)' }}>
        <circle
          cx={size / 2}
          cy={size / 2}
          r={size / 2 - strokeWidth}
          fill="none"
          stroke={premiumColors.surface.border}
          strokeWidth={strokeWidth}
        />
        <motion.circle
          cx={size / 2}
          cy={size / 2}
          r={size / 2 - strokeWidth}
          fill="none"
          stroke={color}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circumference}
          strokeDashoffset={circumference}
          style={{
            filter: `drop-shadow(0 0 4px ${color}80)`,
            transition: `stroke-dashoffset ${animated ? '0.8s' : '0s'} cubic-bezier(0.4, 0, 0.2, 1)`,
          }}
          initial={{ strokeDashoffset: circumference }}
          animate={{ strokeDashoffset: offset }}
          transition={{ duration: animated ? 0.8 : 0, ease: [0.34, 1.56, 0.64, 1] }}
        />
      </svg>
      {showValue && (
        <div style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <span style={{ ...typography.labelLarge, color: premiumColors.text.primary, fontWeight: 700 }}>
            {Math.round(progress * 100)}%
          </span>
        </div>
      )}
    </div>
  );
}

// ============================================
// EXPORTS
// ============================================

export type {
  PremiumButtonProps,
  PremiumCardProps,
  PremiumInputProps,
  PremiumSliderProps,
  PremiumToggleProps,
  PremiumTabBarProps,
  PremiumBadgeProps,
  PremiumMetricCardProps,
  PremiumSectionHeaderProps,
  PremiumEmptyStateProps,
  PremiumTooltipProps,
  PremiumDropdownProps,
  PremiumProgressRingProps,
};

export {
  premiumColors,
  premiumGradients,
  premiumShadows,
  transitions,
  typography,
  spacing,
  radius,
  animations,
  zIndex,
  premiumColors as colors,
  premiumGradients as gradients,
  premiumShadows as shadows,
  TGKLogo,
};
}
}
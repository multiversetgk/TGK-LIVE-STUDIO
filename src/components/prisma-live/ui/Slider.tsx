import React, { useState, useRef, useEffect } from 'react';

interface SliderProps {
  value: number;
  min?: number;
  max?: number;
  step?: number;
  label: string;
  valueLabel?: string;
  color?: string;
  onChange: (value: number) => void;
  className?: string;
}

export function Slider({
  value,
  min = 0,
  max = 100,
  step = 1,
  label,
  valueLabel,
  color = '#CCFF00',
  onChange,
  className = '',
}: SliderProps) {
  const [dragging, setDragging] = useState(false);
  const trackRef = useRef<HTMLDivElement>(null);

  const handleMouseMove = (e: MouseEvent) => {
    if (!trackRef.current || !dragging) return;
    const rect = trackRef.current.getBoundingClientRect();
    const pct = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    const val = min + pct * (max - min);
    onChange(Math.round(val / step) * step);
  };

  const handleMouseUp = () => setDragging(false);

  // Attach global listeners when dragging starts
  useEffect(() => {
    if (dragging) {
      window.addEventListener('mousemove', handleMouseMove);
      window.addEventListener('mouseup', handleMouseUp);
    }
    return () => {
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
    };
  }, [dragging]);

  const pct = ((value - min) / (max - min)) * 100;

  return (
    <div className={`flex flex-col gap-2 ${className}`}>
      <div className="flex items-baseline justify-between gap-2">
        <span className="text-[#94A3B8] text-sm">{label}</span>
        <span className="text-[#F8FAFC] font-mono text-sm">{valueLabel ?? value}</span>
      </div>
      <div
        ref={trackRef}
        className="relative h-2 w-full rounded-full bg-[#262940] cursor-pointer overflow-hidden"
        onMouseDown={(e) => {
          setDragging(true);
          const rect = trackRef.current!.getBoundingClientRect();
          const pct = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
          const val = min + pct * (max - min);
          onChange(Math.round(val / step) * step);
        }}
      >
        <div
          className={`absolute left-0 top-0 h-full rounded-full bg-gradient-to-r from-[#22D3EE] to-[#CCFF00] shadow-[0_0_10px_rgba(204,255,0,0.4)]`}
          style={{ width: `${pct}%` }}
        />
        <div
          className={`absolute left-[calc(${pct}% - 6px)] top-[-6px] h-4 w-4 rounded-full bg-[#CCFF00] shadow-[0_0_8px_rgba(204,255,0,0.6)] transition-transform duration-100 ${
            dragging ? 'scale-110' : ''
          }`}
        />
      </div>
    </div>
  );
}

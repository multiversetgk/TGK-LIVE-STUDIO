import React from 'react';

interface ToggleProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: string;
  className?: string;
}

export function Toggle({ checked, onChange, label, className = '' }: ToggleProps) {
  return (
    <div className={`flex items-center gap-4 ${className}`}>
      <button
        role="switch"
        aria-checked={checked}
        onChange={(e) => {
          e.preventDefault();
          onChange(!checked);
        }}
        onClick={(e) => e.preventDefault()}
        className={`relative inline-flex h-6 w-12 shrink-0 cursor-pointer rounded-full border-2 transition-colors duration-200 focus:outline-none ${
          checked
            ? 'border-[#CCFF00] bg-[#CCFF00] shadow-[0_0_12px_rgba(204,255,0,0.5)]'
            : 'border-[#262940] bg-[#08090F]'
        }`}
      >
        <span
          className={`block h-4 w-4 rounded-full bg-[#08090F] border border-white shadow ring-0 transition-transform duration-200 ${
            checked ? 'translate-x-6' : 'translate-x-1'
          }`}
        />
      </button>
      {label && <span className="text-[#94A3B8] text-sm">{label}</span>}
    </div>
  );
}

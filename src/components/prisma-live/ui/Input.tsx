import React from 'react';

interface InputProps extends React.InputHTMLAttributes<HTMLInputElement> {
  label?: string;
}

export function Input({ label, className = '', ...props }: InputProps) {
  return (
    <div className={`flex flex-col gap-1.5 ${className}`}>
      {label && <span className="text-[#94A3B8] text-sm">{label}</span>}
      <input
        className="w-full rounded-xl border border-[#262940] bg-[#08090F] px-4 py-2.5 text-[#F8FAFC] focus:border-[#CCFF00] focus:ring-1 focus:ring-[#CCFF00] outline-none transition-colors"
        {...props}
      />
    </div>
  );
}

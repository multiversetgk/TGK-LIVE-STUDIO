import React from 'react';

interface CardProps extends React.HTMLAttributes<HTMLDivElement> {
  padded?: boolean;
  highlighted?: boolean;
}

export function Card({
  className = '',
  padded = true,
  highlighted = false,
  children,
  ...props
}: CardProps) {
  return (
    <div
      className={`rounded-2xl border border-[#262940] bg-[#11131E] ${
        padded ? 'p-5' : 'p-0'
      } ${highlighted ? 'ring-1 ring-[#CCFF00]/40 shadow-[0_0_20px_rgba(204,255,0,0.15)]' : ''} ${className}`}
      {...props}
    >
      {children}
    </div>
  );
}

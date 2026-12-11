import React from 'react';
import { Shield } from 'lucide-react';
import { cn } from '../../utils/cn';

interface LogoProps {
  /** Second line under the wordmark. Pass null to hide it. */
  tagline?: string | null;
  size?: 'sm' | 'md' | 'lg';
  className?: string;
}

/** The PharmaChain mark: indigo shield tile + wordmark. Same everywhere in the app. */
const Logo: React.FC<LogoProps> = ({ tagline = 'Compliance', size = 'md', className }) => {
  const tile = size === 'lg' ? 'p-3 rounded-2xl' : size === 'sm' ? 'p-1.5 rounded-lg' : 'p-2 rounded-xl';
  const icon = size === 'lg' ? 'h-9 w-9' : size === 'sm' ? 'h-5 w-5' : 'h-6 w-6';
  const word = size === 'lg' ? 'text-2xl' : size === 'sm' ? 'text-[15px]' : 'text-base';
  return (
    <span className={cn('inline-flex items-center gap-3', className)}>
      <span className={cn('flex bg-indigo-500/[0.14] border border-indigo-500/35', tile)}>
        <Shield className={cn(icon, 'text-indigo-400')} strokeWidth={1.75} aria-hidden="true" />
      </span>
      <span className="leading-tight">
        <span className={cn('block font-display font-bold text-white tracking-tight', word)}>PharmaChain</span>
        {tagline && (
          <span className="block text-[10px] font-semibold uppercase tracking-[0.18em] text-white/60">{tagline}</span>
        )}
      </span>
    </span>
  );
};

export default Logo;

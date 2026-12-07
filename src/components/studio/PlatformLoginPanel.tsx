import React, { useState } from 'react';
import {
  Check,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Copy,
  ExternalLink,
  KeyRound,
  LogOut,
  ShieldCheck,
  User,
  X,
} from 'lucide-react';
import {
  OFFICIAL_PLATFORM_API_REQUIREMENTS,
  OAuthProviderId,
  PlatformAuthStatusSnapshot,
} from '../../studio/platformAuth';

export const GoogleLogoMark: React.FC<{ className?: string }> = ({ className = 'h-4 w-4' }) => (
  <svg aria-hidden="true" viewBox="0 0 24 24" className={className}>
    <path
      fill="#EA4335"
      d="M12 10.2v3.9h5.4c-.2 1.2-.9 2.3-1.9 3v2.5h3.1c1.8-1.7 2.9-4.1 2.9-7 0-.7-.1-1.3-.2-2H12z"
    />
    <path
      fill="#34A853"
      d="M12 22c2.6 0 4.8-.9 6.4-2.4l-3.1-2.5c-.9.6-2 1-3.3 1-2.5 0-4.7-1.7-5.5-4H3.3v2.6C4.9 19.8 8.2 22 12 22z"
    />
    <path
      fill="#FBBC05"
      d="M6.5 14.1c-.2-.6-.3-1.3-.3-2.1s.1-1.5.3-2.1V7.3H3.3C2.5 8.8 2 10.4 2 12s.5 3.2 1.3 4.7l3.2-2.6z"
    />
    <path
      fill="#4285F4"
      d="M12 5.9c1.4 0 2.7.5 3.7 1.4l2.8-2.8C16.8 2.9 14.6 2 12 2 8.2 2 4.9 4.2 3.3 7.3l3.2 2.6c.8-2.3 3-4 5.5-4z"
    />
  </svg>
);

export const FacebookLogoMark: React.FC<{ className?: string }> = ({ className = 'h-4 w-4' }) => (
  <svg aria-hidden="true" viewBox="0 0 24 24" className={className} fill="currentColor">
    <path d="M22 12.07C22 6.51 17.52 2 12 2S2 6.51 2 12.07c0 5.02 3.66 9.18 8.44 9.93v-7.03H7.9v-2.9h2.54V9.85c0-2.52 1.49-3.91 3.78-3.91 1.09 0 2.24.2 2.24.2v2.47h-1.26c-1.24 0-1.63.78-1.63 1.57v1.89h2.78l-.44 2.9h-2.34V22c4.78-.75 8.43-4.91 8.43-9.93z" />
  </svg>
);

interface PlatformLoginPanelProps {
  authStatus: PlatformAuthStatusSnapshot;
  busyProvider: OAuthProviderId | null;
  authNotice: string | null;
  authFallbackUrl?: string | null;
  onLogin: (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => void;
  onDisconnect: (provider: OAuthProviderId) => void;
  onClearNotice?: () => void;
  compact?: boolean;
  defaultGuideOpen?: boolean;
  hideGuide?: boolean;
}

export const PlatformLoginPanel: React.FC<PlatformLoginPanelProps> = ({
  authStatus,
  busyProvider,
  authNotice,
  authFallbackUrl = null,
  onLogin,
  onDisconnect,
  onClearNotice,
  compact = false,
  defaultGuideOpen = false,
  hideGuide = false,
}) => {
  const [guideOpen, setGuideOpen] = useState<boolean>(defaultGuideOpen);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const [fbScopeMode, setFbScopeMode] = useState<'live' | 'basic'>('live');

  const copyValue = (key: string, value: string) => {
    if (typeof navigator !== 'undefined' && navigator.clipboard) {
      navigator.clipboard.writeText(value).catch(() => {});
    }
    setCopiedKey(key);
    setTimeout(() => setCopiedKey((prev) => (prev === key ? null : prev)), 1800);
  };

  return (
    <div data-testid="platform-login-panel" className="space-y-3 text-xs">
      {/* Login Cards: Google / YouTube & Facebook */}
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
        {/* Google / YouTube Login Card */}
        <div className="rounded-2xl border border-[#23263A] bg-[#0B0D16] p-3.5 space-y-2.5">
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <span className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-white">
                  <GoogleLogoMark className="h-4 w-4" />
                </span>
                <span className="font-bold text-white">Google / YouTube</span>
              </div>
              <p className="mt-1 text-[11px] text-[#94A3B8]">
                {authStatus.youtube
                  ? `${authStatus.youtube.title}${authStatus.youtube.handle ? ` (${authStatus.youtube.handle})` : ''}`
                  : 'Sign in with Google · YouTube Live & Chat'}
              </p>
            </div>
            <span
              className={`shrink-0 font-mono text-[10px] font-bold ${
                authStatus.youtube
                  ? 'text-[#34D399]'
                  : authStatus.youtubeConfigured
                    ? 'text-[#34D399]'
                    : 'text-[#F59E0B]'
              }`}
            >
              {authStatus.youtube
                ? 'CONNECTED'
                : authStatus.youtubeConfigured
                  ? 'READY'
                  : 'ADD KEYS'}
            </span>
          </div>

          {authStatus.youtube ? (
            <div className="flex items-center justify-between gap-2 rounded-xl border border-[#10B981]/35 bg-[#10B981]/10 px-2.5 py-2">
              <div className="min-w-0 flex items-center gap-1.5 text-[#6EE7B7]">
                <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
                <span className="truncate font-semibold">
                  {authStatus.youtube.title}
                  {authStatus.youtube.subscriberCount
                    ? ` · ${authStatus.youtube.subscriberCount} subs`
                    : ''}
                </span>
              </div>
              <button
                type="button"
                data-testid="disconnect-youtube-btn"
                onClick={() => onDisconnect('youtube')}
                className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-[#F43F5E]/40 bg-[#F43F5E]/10 px-2 py-1 text-[11px] font-semibold text-[#FDA4AF] cursor-pointer"
              >
                <LogOut className="h-3 w-3" />
                <span>Logout</span>
              </button>
            </div>
          ) : (
            <button
              type="button"
              data-testid="login-youtube-btn"
              disabled={busyProvider === 'youtube'}
              onClick={() => {
                if (!authStatus.youtubeConfigured) setGuideOpen(true);
                onLogin('youtube', 'live');
              }}
              className="inline-flex w-full min-h-[42px] items-center justify-center gap-2 rounded-xl bg-white px-3.5 py-2 text-xs font-extrabold text-[#11131E] hover:bg-[#F1F5F9] disabled:opacity-50 cursor-pointer"
            >
              <GoogleLogoMark className="h-4 w-4 shrink-0" />
              <span>
                {busyProvider === 'youtube'
                  ? 'Opening Google Sign-In...'
                  : 'Continue with Google / YouTube'}
              </span>
            </button>
          )}
        </div>

        {/* Facebook Login Card */}
        <div className="rounded-2xl border border-[#23263A] bg-[#0B0D16] p-3.5 space-y-2.5">
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <span className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#1877F2] text-white">
                  <FacebookLogoMark className="h-4 w-4" />
                </span>
                <span className="font-bold text-white">Facebook Login</span>
              </div>
              <p className="mt-1 text-[11px] text-[#94A3B8]">
                {authStatus.facebook
                  ? `${authStatus.facebook.name} · ${authStatus.facebook.pages.length} Page(s)`
                  : 'Sign in with Facebook · Pages & Live Video'}
              </p>
            </div>
            <span
              className={`shrink-0 font-mono text-[10px] font-bold ${
                authStatus.facebook
                  ? 'text-[#34D399]'
                  : authStatus.facebookConfigured
                    ? 'text-[#34D399]'
                    : 'text-[#F59E0B]'
              }`}
            >
              {authStatus.facebook
                ? 'CONNECTED'
                : authStatus.facebookConfigured
                  ? 'READY'
                  : 'ADD KEYS'}
            </span>
          </div>

          {authStatus.facebook ? (
            <div className="flex items-center justify-between gap-2 rounded-xl border border-[#10B981]/35 bg-[#10B981]/10 px-2.5 py-2">
              <div className="min-w-0 flex items-center gap-1.5 text-[#6EE7B7]">
                <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
                <span className="truncate font-semibold">
                  {authStatus.facebook.name} ({authStatus.facebook.pages.length} Page
                  {authStatus.facebook.pages.length === 1 ? '' : 's'})
                </span>
              </div>
              <button
                type="button"
                data-testid="disconnect-facebook-btn"
                onClick={() => onDisconnect('facebook')}
                className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-[#F43F5E]/40 bg-[#F43F5E]/10 px-2 py-1 text-[11px] font-semibold text-[#FDA4AF] cursor-pointer"
              >
                <LogOut className="h-3 w-3" />
                <span>Logout</span>
              </button>
            </div>
          ) : (
            <div className="space-y-1.5">
              <button
                type="button"
                data-testid="login-facebook-btn"
                disabled={busyProvider === 'facebook'}
                onClick={() => {
                  if (!authStatus.facebookConfigured) setGuideOpen(true);
                  onLogin('facebook', fbScopeMode);
                }}
                className="inline-flex w-full min-h-[42px] items-center justify-center gap-2 rounded-xl bg-[#1877F2] px-3.5 py-2 text-xs font-extrabold text-white hover:bg-[#1565D8] disabled:opacity-50 cursor-pointer"
              >
                <FacebookLogoMark className="h-4 w-4 shrink-0" />
                <span>
                  {busyProvider === 'facebook'
                    ? 'Opening Facebook Login...'
                    : 'Continue with Facebook'}
                </span>
              </button>
              {!compact && (
                <div className="flex items-center justify-between text-[10px] text-[#94A3B8]">
                  <span>Facebook scope:</span>
                  <div className="flex items-center gap-1.5">
                    <button
                      type="button"
                      onClick={() => setFbScopeMode('live')}
                      className={`rounded px-1.5 py-0.5 font-mono cursor-pointer ${
                        fbScopeMode === 'live'
                          ? 'bg-[#7C3AED]/30 text-[#E9D5FF]'
                          : 'text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      Live Pages
                    </button>
                    <button
                      type="button"
                      onClick={() => setFbScopeMode('basic')}
                      className={`rounded px-1.5 py-0.5 font-mono cursor-pointer ${
                        fbScopeMode === 'basic'
                          ? 'bg-[#7C3AED]/30 text-[#E9D5FF]'
                          : 'text-[#94A3B8] hover:text-white'
                      }`}
                    >
                      Basic Profile
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </div>

      {/* Inline Status / Setup Feedback Notice (+ direct link fallback if browser blocked popup) */}
      {authNotice && (
        <div
          data-testid="platform-auth-notice"
          className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[#7C3AED]/45 bg-[#181330] px-3.5 py-2.5 text-[11px] text-[#E9D5FF]"
        >
          <div className="space-y-1">
            <div>{authNotice}</div>
            {authFallbackUrl && (
              <a
                href={authFallbackUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 font-bold text-[#22D3EE] underline"
              >
                <span>Open Sign-In Window Directly</span>
                <ExternalLink className="h-3 w-3" />
              </a>
            )}
          </div>
          {onClearNotice && (
            <button
              type="button"
              onClick={onClearNotice}
              className="shrink-0 text-[#CBD5E1] hover:text-white cursor-pointer"
            >
              Dismiss
            </button>
          )}
        </div>
      )}

      {/* Expandable Official YouTube & Facebook API Setup Guide */}
      {!hideGuide && (
        <div className="rounded-2xl border border-[#23263A] bg-[#0B0D16]">
          <button
            type="button"
            data-testid="toggle-api-setup-guide-btn"
            aria-expanded={guideOpen}
            onClick={() => setGuideOpen((prev) => !prev)}
            className="flex w-full items-center justify-between gap-2 px-3.5 py-2.5 text-left cursor-pointer"
          >
            <span className="inline-flex items-center gap-2 font-semibold text-[#CBD5E1]">
              <KeyRound className="h-3.5 w-3.5 text-[#22D3EE]" />
              <span>
                Google/YouTube &amp; Facebook API Setup Guide (Redirect URIs &amp; Scopes)
              </span>
            </span>
            {guideOpen ? (
              <ChevronUp className="h-4 w-4 text-[#94A3B8] shrink-0" />
            ) : (
              <ChevronDown className="h-4 w-4 text-[#94A3B8] shrink-0" />
            )}
          </button>

          {guideOpen && (
            <div
              data-testid="api-setup-guide-content"
              className="space-y-4 border-t border-[#1F2337] p-3.5 text-[11px]"
            >
              {/* Copyable Callback URLs */}
              <div className="space-y-2 rounded-xl border border-[#23263A] bg-[#08090F] p-3">
                <div className="flex items-center gap-1.5 font-semibold text-white">
                  <ShieldCheck className="h-3.5 w-3.5 text-[#22D3EE]" />
                  <span>Authorized Redirect / Callback URIs (Add to Google Cloud &amp; Meta App)</span>
                </div>
                {(
                  [
                    ['yt-cb', 'Google / YouTube Redirect URI', authStatus.callbackUrls.youtube],
                    ['fb-cb', 'Facebook Redirect URI', authStatus.callbackUrls.facebook],
                  ] as const
                ).map(([key, label, url]) => (
                  <div
                    key={key}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#1F2337] bg-[#11131E] px-2.5 py-1.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="text-[10px] text-[#94A3B8]">{label}</div>
                      <div className="truncate font-mono text-[11px] text-[#22D3EE]">{url}</div>
                    </div>
                    <button
                      type="button"
                      onClick={() => copyValue(key, url)}
                      className="inline-flex items-center gap-1 rounded-lg border border-[#2A2E45] bg-[#171A29] px-2 py-1 text-[10px] font-medium text-[#CBD5E1] hover:text-white cursor-pointer"
                    >
                      {copiedKey === key ? (
                        <>
                          <Check className="h-3 w-3 text-[#34D399]" />
                          <span>Copied</span>
                        </>
                      ) : (
                        <>
                          <Copy className="h-3 w-3" />
                          <span>Copy</span>
                        </>
                      )}
                    </button>
                  </div>
                ))}
              </div>

              {/* Per-Provider Official Requirements */}
              <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
                {OFFICIAL_PLATFORM_API_REQUIREMENTS.map((req) => (
                  <div
                    key={req.provider}
                    className="rounded-xl border border-[#23263A] bg-[#11131E] p-3 space-y-2"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-bold text-white">
                        {req.provider === 'youtube' ? 'Google / YouTube APIs' : 'Facebook Login APIs'}
                      </span>
                      <span className="font-mono text-[10px] text-[#22D3EE]">
                        {req.consoleName}
                      </span>
                    </div>

                    <div>
                      <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
                        APIs / Products to Enable
                      </div>
                      <ul className="mt-1 space-y-0.5 text-[#CBD5E1]">
                        {req.apisToEnable.map((api) => (
                          <li key={api}>• {api}</li>
                        ))}
                      </ul>
                    </div>

                    <div>
                      <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
                        Required OAuth Scopes
                      </div>
                      <ul className="mt-1 space-y-0.5">
                        {req.requiredScopes.map((s) => (
                          <li key={s.scope} className="text-[#94A3B8]">
                            <span className="font-mono text-[#22D3EE]">{s.scope}</span> —{' '}
                            {s.purpose}
                          </li>
                        ))}
                      </ul>
                    </div>

                    <div>
                      <div className="text-[10px] font-semibold uppercase tracking-wider text-[#94A3B8]">
                        AI Studio Secrets (Server-Side Only)
                      </div>
                      <div className="mt-1 flex flex-wrap gap-1.5">
                        {req.requiredEnvSecrets.map((sec) => (
                          <span
                            key={sec.key}
                            className="rounded border border-[#2A2E45] bg-[#08090F] px-2 py-0.5 font-mono text-[10px] text-[#E2E8F0]"
                          >
                            {sec.key}
                          </span>
                        ))}
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

interface AccountLoginModalProps {
  open: boolean;
  onClose: () => void;
  onOpenProfileTab: () => void;
  authStatus: PlatformAuthStatusSnapshot;
  busyProvider: OAuthProviderId | null;
  authNotice: string | null;
  authFallbackUrl?: string | null;
  onLogin: (provider: OAuthProviderId, scopeMode?: 'basic' | 'live') => void;
  onDisconnect: (provider: OAuthProviderId) => void;
  onClearNotice?: () => void;
}

export const AccountLoginModal: React.FC<AccountLoginModalProps> = ({
  open,
  onClose,
  onOpenProfileTab,
  authStatus,
  busyProvider,
  authNotice,
  authFallbackUrl,
  onLogin,
  onDisconnect,
  onClearNotice,
}) => {
  if (!open) return null;

  return (
    <div
      data-testid="account-login-modal"
      role="dialog"
      aria-modal="true"
      aria-label="Sign in to TGK STUDIO"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
    >
      <div className="w-full max-w-xl rounded-2xl border border-[#342A5E] bg-[#11131E] p-5 sm:p-6 shadow-[0_24px_64px_rgba(0,0,0,0.65)] space-y-4 max-h-[90vh] overflow-y-auto">
        <div className="flex items-start justify-between gap-3 border-b border-[#1F2337] pb-3.5">
          <div className="flex items-center gap-3">
            <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-[#7C3AED]/60 bg-[#1B1433] text-[#C084FC]">
              <User className="h-5 w-5" />
            </div>
            <div>
              <h2 className="text-base font-extrabold text-white">
                Sign in to TGK STUDIO 5.0
              </h2>
              <p className="text-xs text-[#94A3B8]">
                Connect your Google / YouTube channel or Facebook account to stream live.
              </p>
            </div>
          </div>
          <button
            type="button"
            aria-label="Close sign in dialog"
            onClick={onClose}
            className="flex h-9 w-9 items-center justify-center rounded-xl border border-[#262940] bg-[#171A29] text-[#94A3B8] hover:text-white cursor-pointer"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <PlatformLoginPanel
          authStatus={authStatus}
          busyProvider={busyProvider}
          authNotice={authNotice}
          authFallbackUrl={authFallbackUrl}
          onLogin={onLogin}
          onDisconnect={onDisconnect}
          onClearNotice={onClearNotice}
        />

        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#1F2337] pt-3">
          <span className="text-[11px] text-[#94A3B8]">
            Tokens stay encrypted on the server and are never stored in browser storage.
          </span>
          <button
            type="button"
            onClick={() => {
              onClose();
              onOpenProfileTab();
            }}
            className="rounded-xl border border-[#2A2E45] bg-[#171A29] px-3.5 py-2 text-xs font-bold text-[#C084FC] hover:text-white cursor-pointer"
          >
            Open Profile &amp; Settings →
          </button>
        </div>
      </div>
    </div>
  );
};

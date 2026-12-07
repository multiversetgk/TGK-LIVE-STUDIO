/**
 * TGK STUDIO — Real Platform OAuth Client & Official API Requirements Guide
 * Handles YouTube (Google OAuth 2.0 + YouTube Data API v3 / Live Streaming API)
 * and Facebook Login (Meta Graph API v21.0 + Live Video API).
 *
 * Security: Session tokens are held strictly in JS/React memory (never localStorage).
 */

export type OAuthProviderId = 'youtube' | 'facebook';

export interface ConnectedYouTubeAccount {
  channelId: string;
  title: string;
  handle: string | null;
  thumbnailUrl: string | null;
  subscriberCount: string | null;
  grantedScopes: string[];
  connectedAtIso: string;
}

export interface ConnectedFacebookPageInfo {
  id: string;
  name: string;
  fanCount: number | null;
  canPublishLive: boolean;
}

export interface ConnectedFacebookAccount {
  userId: string;
  name: string;
  pictureUrl: string | null;
  pages: ConnectedFacebookPageInfo[];
  grantedScopes: string[];
  connectedAtIso: string;
}

export interface PlatformAuthStatusSnapshot {
  youtubeConfigured: boolean;
  facebookConfigured: boolean;
  callbackUrls: {
    youtube: string;
    facebook: string;
  };
  youtube: ConnectedYouTubeAccount | null;
  facebook: ConnectedFacebookAccount | null;
}

export interface OfficialApiRequirement {
  provider: OAuthProviderId;
  consoleName: string;
  consoleUrl: string;
  apisToEnable: string[];
  requiredScopes: Array<{ scope: string; purpose: string }>;
  requiredEnvSecrets: Array<{ key: string; description: string }>;
  eligibilityNotes: string[];
}

export const OFFICIAL_PLATFORM_API_REQUIREMENTS: ReadonlyArray<OfficialApiRequirement> = [
  {
    provider: 'youtube',
    consoleName: 'Google Cloud Console',
    consoleUrl: 'https://console.cloud.google.com/apis/library/youtube.googleapis.com',
    apisToEnable: [
      'YouTube Data API v3 (includes YouTube Live Streaming API: liveBroadcasts, liveStreams, liveChatMessages)',
      'Google OAuth Consent Screen (External -> add your Gmail under Test Users while in Testing mode)',
      'OAuth 2.0 Client ID (Application type: Web application for web preview; Android client + AppAuth PKCE for APK)',
    ],
    requiredScopes: [
      {
        scope: 'https://www.googleapis.com/auth/youtube',
        purpose: 'Create, bind, and transition YouTube Live broadcasts & streams',
      },
      {
        scope: 'https://www.googleapis.com/auth/youtube.force-ssl',
        purpose: 'Read & moderate live chat messages and broadcast settings',
      },
      {
        scope: 'openid email profile',
        purpose: 'Identify the signed-in creator channel safely',
      },
    ],
    requiredEnvSecrets: [
      { key: 'YOUTUBE_CLIENT_ID', description: 'Google OAuth 2.0 Web Client ID' },
      { key: 'YOUTUBE_CLIENT_SECRET', description: 'Google OAuth 2.0 Web Client Secret (server-side only)' },
    ],
    eligibilityNotes: [
      'Your YouTube channel must have Live Streaming enabled (first-time activation takes 24 hours on YouTube).',
      'Supports Private and Unlisted test streams natively via YouTube Live API.',
    ],
  },
  {
    provider: 'facebook',
    consoleName: 'Meta for Developers',
    consoleUrl: 'https://developers.facebook.com/apps/',
    apisToEnable: [
      'Facebook Login for Business / Web (Valid OAuth Redirect URIs configured)',
      'Meta Graph API v21.0 — Live Video API',
    ],
    requiredScopes: [
      {
        scope: 'public_profile',
        purpose: 'Sign in with Facebook and display creator identity',
      },
      {
        scope: 'pages_show_list',
        purpose: 'List Facebook Pages managed by the creator',
      },
      {
        scope: 'pages_manage_posts',
        purpose: 'Publish and manage Live Video posts on a Facebook Page',
      },
      {
        scope: 'pages_read_engagement',
        purpose: 'Read live viewer comments and engagement metrics',
      },
      {
        scope: 'publish_video',
        purpose: 'Create RTMPS live video sessions on approved Pages/profiles',
      },
    ],
    requiredEnvSecrets: [
      { key: 'FACEBOOK_APP_ID', description: 'Meta App ID from App Settings -> Basic' },
      { key: 'FACEBOOK_APP_SECRET', description: 'Meta App Secret (server-side only)' },
    ],
    eligibilityNotes: [
      'Meta App Review is required before public creators can use publish_video and pages_manage_posts.',
      'Meta requires accounts to be at least 60 days old and Pages to have at least 100 followers to go live.',
      'All Facebook Live streams require encrypted RTMPS.',
    ],
  },
];

export function isTrustedOAuthMessageOrigin(origin: string, currentOrigin: string): boolean {
  if (!origin) return false;
  if (origin === currentOrigin) return true;
  try {
    const parsed = new URL(origin);
    return (
      parsed.hostname === 'localhost' ||
      parsed.hostname === '127.0.0.1' ||
      parsed.hostname.endsWith('.run.app')
    );
  } catch {
    return false;
  }
}

export function buildFallbackCallbackUrls(origin: string): { youtube: string; facebook: string } {
  const clean = origin.replace(/\/+$/, '');
  return {
    youtube: `${clean}/auth/youtube/callback`,
    facebook: `${clean}/auth/facebook/callback`,
  };
}

export async function fetchPlatformAuthStatus(
  sessionToken: string | null,
): Promise<PlatformAuthStatusSnapshot> {
  const headers: Record<string, string> = {};
  if (sessionToken) {
    headers.Authorization = `Bearer ${sessionToken}`;
  }
  const res = await fetch('/api/auth/status', { headers });
  if (!res.ok) {
    throw new Error(`Auth status HTTP ${res.status}`);
  }
  return (await res.json()) as PlatformAuthStatusSnapshot;
}

export interface StartOAuthResult {
  started: boolean;
  configured: boolean;
  authUrl?: string;
  error?: string;
  redirectUri?: string;
  requiredEnvVars?: string[];
}

export async function startPlatformOAuthPopup(
  provider: OAuthProviderId,
  sessionToken: string | null,
  scopeMode?: 'basic' | 'live' | 'readonly',
): Promise<StartOAuthResult> {
  const query = scopeMode ? `?scopeMode=${encodeURIComponent(scopeMode)}` : '';
  const headers: Record<string, string> = {};
  if (sessionToken) {
    headers.Authorization = `Bearer ${sessionToken}`;
  }

  // Open popup synchronously inside user click gesture so mobile/desktop browsers never block it
  let preOpenedPopup: Window | null = null;
  if (typeof window !== 'undefined' && typeof window.open === 'function') {
    preOpenedPopup = window.open(
      'about:blank',
      `tgk_oauth_${provider}`,
      'width=580,height=720,menubar=no,toolbar=no,status=no',
    );
    if (preOpenedPopup) {
      try {
        preOpenedPopup.document.title = 'TGK STUDIO · Connecting Account...';
        preOpenedPopup.document.body.innerHTML =
          '<div style="background:#08090F;color:#F8FAFC;font-family:system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;">Connecting securely...</div>';
      } catch {
        /* ignore cross-origin restrictions */
      }
    }
  }

  let res: Response;
  let data: {
    configured?: boolean;
    url?: string;
    error?: string;
    redirectUri?: string;
    requiredEnvVars?: string[];
  };
  try {
    res = await fetch(`/api/auth/${provider}/url${query}`, { headers });
    data = (await res.json()) as typeof data;
  } catch {
    if (preOpenedPopup && !preOpenedPopup.closed) preOpenedPopup.close();
    return {
      started: false,
      configured: false,
      error: 'Unable to reach OAuth server. Please try again.',
    };
  }

  if (!res.ok || !data.configured || !data.url) {
    if (preOpenedPopup && !preOpenedPopup.closed) preOpenedPopup.close();
    return {
      started: false,
      configured: Boolean(data.configured),
      error:
        data.error ||
        `${provider === 'youtube' ? 'Google / YouTube' : 'Facebook'} OAuth is not configured yet.`,
      redirectUri: data.redirectUri,
      requiredEnvVars: data.requiredEnvVars,
    };
  }

  if (preOpenedPopup && !preOpenedPopup.closed) {
    preOpenedPopup.location.href = data.url;
    return { started: true, configured: true, authUrl: data.url, redirectUri: data.redirectUri };
  }

  // Fallback if synchronous pre-open was blocked
  const popup = window.open(
    data.url,
    `tgk_oauth_${provider}`,
    'width=580,height=720,menubar=no,toolbar=no,status=no',
  );
  if (!popup) {
    return {
      started: false,
      configured: true,
      authUrl: data.url,
      error: 'Popup was blocked by your browser. Tap the direct login link below to sign in.',
    };
  }

  return { started: true, configured: true, authUrl: data.url, redirectUri: data.redirectUri };
}

export async function disconnectPlatformOAuth(
  provider: OAuthProviderId,
  sessionToken: string | null,
): Promise<void> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (sessionToken) {
    headers.Authorization = `Bearer ${sessionToken}`;
  }
  await fetch(`/api/auth/${provider}/disconnect`, { method: 'POST', headers });
}

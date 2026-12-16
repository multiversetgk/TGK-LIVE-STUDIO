import 'dotenv/config';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import express, { type Request, type Response, type NextFunction } from 'express';
import jwt from 'jsonwebtoken';
import bcrypt from 'bcryptjs';
import { getPrismaClient } from './src/lib/prisma';

function parseCliArg(flag: string): string | undefined {
  const idx = process.argv.indexOf(flag);
  if (idx !== -1 && process.argv[idx + 1] && !process.argv[idx + 1].startsWith('--')) {
    return process.argv[idx + 1];
  }
  const prefix = `${flag}=`;
  const inline = process.argv.find((a) => a.startsWith(prefix));
  return inline ? inline.slice(prefix.length) : undefined;
}

const PORT = Number(parseCliArg('--port') || process.env.PORT || 3000);
const HOST = parseCliArg('--host') || '0.0.0.0';
const STATE_TTL_MS = 10 * 60 * 1000;
const SESSION_TTL_MS = 12 * 60 * 60 * 1000;

interface OAuthStateEntry {
  provider: 'youtube' | 'facebook';
  createdAt: number;
  sessionToken: string | null;
}

export interface ConnectedYouTubeProfile {
  channelId: string;
  title: string;
  handle: string | null;
  thumbnailUrl: string | null;
  subscriberCount: string | null;
  grantedScopes: string[];
  connectedAtIso: string;
}

export interface ConnectedFacebookPage {
  id: string;
  name: string;
  fanCount: number | null;
  canPublishLive: boolean;
}

export interface ConnectedFacebookProfile {
  userId: string;
  name: string;
  pictureUrl: string | null;
  pages: ConnectedFacebookPage[];
  grantedScopes: string[];
  connectedAtIso: string;
}

interface ServerSessionRecord {
  createdAt: number;
  youtube?: {
    accessToken: string;
    refreshToken?: string;
    expiresAt: number;
    profile: ConnectedYouTubeProfile;
  };
  facebook?: {
    accessToken: string;
    expiresAt: number;
    profile: ConnectedFacebookProfile;
  };
}

const pendingStates = new Map<string, OAuthStateEntry>();
const sessions = new Map<string, ServerSessionRecord>();

function pruneExpired(): void {
  const now = Date.now();
  for (const [k, v] of pendingStates.entries()) {
    if (now - v.createdAt > STATE_TTL_MS) pendingStates.delete(k);
  }
  for (const [k, v] of sessions.entries()) {
    if (now - v.createdAt > SESSION_TTL_MS) sessions.delete(k);
  }
}

function getBaseAppUrl(): string {
  const raw = (process.env.APP_URL || '').trim();
  if (raw && raw !== 'MY_APP_URL' && /^https?:\/\//i.test(raw)) {
    return raw.replace(/\/+$/, '');
  }
  return `http://localhost:${PORT}`;
}

function extractBearerToken(req: Request): string | null {
  const header = req.headers.authorization;
  if (!header || !header.startsWith('Bearer ')) return null;
  const token = header.slice('Bearer '.length).trim();
  return token.length >= 32 ? token : null;
}

function isYouTubeConfigured(): boolean {
  return Boolean(
    process.env.YOUTUBE_CLIENT_ID?.trim() && process.env.YOUTUBE_CLIENT_SECRET?.trim(),
  );
}

function isFacebookConfigured(): boolean {
  return Boolean(
    process.env.FACEBOOK_APP_ID?.trim() && process.env.FACEBOOK_APP_SECRET?.trim(),
  );
}

// ────────────────────────── JWT AUTH HELPERS ──────────────────────────
const JWT_SECRET = process.env.JWT_SECRET ?? 'tgk_studio_dev_secret_change_me';
const JWT_EXPIRES_IN = '7d';

export interface AuthenticatedRequest extends Request {
  user?: { id: string; email: string; name?: string };
}

function hashPassword(password: string): string {
  return bcrypt.hashSync(password, 10);
}

function comparePassword(plain: string, hash: string): boolean {
  return bcrypt.compareSync(plain, hash);
}

function signToken(userId: string, email: string): string {
  return jwt.sign({ userId, email }, JWT_SECRET, { expiresIn: JWT_EXPIRES_IN });
}

function verifyToken(token: string): { userId: string; email: string } | null {
  try {
    const decoded = jwt.verify(token, JWT_SECRET) as { userId: string; email: string };
    return decoded;
  } catch {
    return null;
  }
}

function authMiddleware(req: AuthenticatedRequest, res: Response, next: NextFunction): void {
  const authHeader = req.headers.authorization;
  if (!authHeader || !authHeader.startsWith('Bearer ')) {
    res.status(401).json({ error: 'Missing or invalid Authorization header.' });
    return;
  }
  const token = authHeader.slice('Bearer '.length).trim();
  const payload = verifyToken(token);
  if (!payload) {
    res.status(401).json({ error: 'Invalid or expired token.' });
    return;
  }
  req.user = { id: payload.userId, email: payload.email };
  next();
}

function renderPopupCallbackHtml(payload: Record<string, unknown>, message: string): string {
  // Escape '<' to prevent script tag breakout in embedded JSON
  const safeJson = JSON.stringify(payload).replace(/</g, '\\u003c');
  const safeMsg = message
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="utf-8" />
    <title>TGK STUDIO · Account Connection</title>
    <style>
      body { background:#08090F; color:#F8FAFC; font-family:system-ui,sans-serif; display:flex; align-items:center; justify-content:center; min-height:100vh; margin:0; padding:24px; text-align:center; }
      .card { max-width:420px; border:1px solid #2A2444; background:#11131E; border-radius:16px; padding:24px; }
      h1 { font-size:16px; margin:0 0 8px; color:#FFFFFF; }
      p { font-size:13px; color:#94A3B8; margin:0; }
    </style>
  </head>
  <body>
    <div class="card">
      <h1>TGK STUDIO</h1>
      <p>${safeMsg}</p>
    </div>
    <script>
      (function () {
        var data = ${safeJson};
        try {
          if (window.opener) {
            window.opener.postMessage(data, window.location.origin);
            window.close();
          }
        } catch (e) {
          // User can close window manually if browser blocks close()
        }
      })();
    </script>
  </body>
</html>`;
}

async function createServer(): Promise<void> {
  const app = express();
  app.set('trust proxy', true);
  app.use(express.json({ limit: '128kb' }));

  // Health & real OAuth configuration + active session status
  app.get('/api/auth/status', (req: Request, res: Response) => {
    pruneExpired();
    const baseUrl = getBaseAppUrl();
    const token = extractBearerToken(req);
    const session = token ? sessions.get(token) : undefined;

    res.json({
      youtubeConfigured: isYouTubeConfigured(),
      facebookConfigured: isFacebookConfigured(),
      callbackUrls: {
        youtube: `${baseUrl}/auth/youtube/callback`,
        facebook: `${baseUrl}/auth/facebook/callback`,
      },
      youtube: session?.youtube?.profile ?? null,
      facebook: session?.facebook?.profile ?? null,
    });
  });

  // ────────────────────────── YOUTUBE OAUTH 2.0 ──────────────────────────
  app.get('/api/auth/youtube/url', (req: Request, res: Response) => {
    pruneExpired();
    const baseUrl = getBaseAppUrl();
    const redirectUri = `${baseUrl}/auth/youtube/callback`;

    if (!isYouTubeConfigured()) {
      res.status(200).json({
        configured: false,
        provider: 'youtube',
        error:
          'YouTube OAuth credentials are not configured yet. Add YOUTUBE_CLIENT_ID and YOUTUBE_CLIENT_SECRET in AI Studio Secrets.',
        redirectUri,
        requiredEnvVars: ['YOUTUBE_CLIENT_ID', 'YOUTUBE_CLIENT_SECRET'],
      });
      return;
    }

    const scopeMode = req.query.scopeMode === 'readonly' ? 'readonly' : 'live';
    const scopes =
      scopeMode === 'readonly'
        ? ['openid', 'email', 'profile', 'https://www.googleapis.com/auth/youtube.readonly']
        : [
            'openid',
            'email',
            'profile',
            'https://www.googleapis.com/auth/youtube',
            'https://www.googleapis.com/auth/youtube.force-ssl',
          ];

    const state = crypto.randomBytes(24).toString('hex');
    pendingStates.set(state, {
      provider: 'youtube',
      createdAt: Date.now(),
      sessionToken: extractBearerToken(req),
    });

    const params = new URLSearchParams({
      client_id: process.env.YOUTUBE_CLIENT_ID!.trim(),
      redirect_uri: redirectUri,
      response_type: 'code',
      scope: scopes.join(' '),
      access_type: 'offline',
      include_granted_scopes: 'true',
      prompt: 'consent',
      state,
    });

    res.json({
      configured: true,
      url: `https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`,
      redirectUri,
      scopes,
    });
  });

  const handleYouTubeCallback = async (req: Request, res: Response) => {
    pruneExpired();
    const code = typeof req.query.code === 'string' ? req.query.code : '';
    const state = typeof req.query.state === 'string' ? req.query.state : '';
    const oauthError = typeof req.query.error === 'string' ? req.query.error : '';

    if (oauthError) {
      res.status(400).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'youtube', error: `YouTube login cancelled (${oauthError}).` },
          'YouTube login was cancelled. You can close this window.',
        ),
      );
      return;
    }

    const stateEntry = state ? pendingStates.get(state) : undefined;
    if (!stateEntry || stateEntry.provider !== 'youtube' || !code) {
      res.status(400).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'youtube', error: 'Invalid or expired YouTube OAuth state.' },
          'Invalid or expired login request. Please try again from TGK STUDIO.',
        ),
      );
      return;
    }
    pendingStates.delete(state);

    if (!isYouTubeConfigured()) {
      res.status(503).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'youtube', error: 'YouTube OAuth secrets are missing on server.' },
          'YouTube OAuth secrets are not configured on the server.',
        ),
      );
      return;
    }

    try {
      const redirectUri = `${getBaseAppUrl()}/auth/youtube/callback`;
      const tokenBody = new URLSearchParams({
        code,
        client_id: process.env.YOUTUBE_CLIENT_ID!.trim(),
        client_secret: process.env.YOUTUBE_CLIENT_SECRET!.trim(),
        redirect_uri: redirectUri,
        grant_type: 'authorization_code',
      });

      const tokenRes = await fetch('https://oauth2.googleapis.com/token', {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: tokenBody.toString(),
      });
      const tokenJson = (await tokenRes.json()) as {
        access_token?: string;
        refresh_token?: string;
        expires_in?: number;
        scope?: string;
        error?: string;
        error_description?: string;
      };

      if (!tokenRes.ok || !tokenJson.access_token) {
        res.status(400).send(
          renderPopupCallbackHtml(
            {
              type: 'OAUTH_AUTH_ERROR',
              provider: 'youtube',
              error: tokenJson.error_description || tokenJson.error || 'Token exchange failed.',
            },
            'Could not complete YouTube authorization. Please verify Redirect URI & Client Secret.',
          ),
        );
        return;
      }

      // Fetch authentic YouTube channel details via YouTube Data API v3
      const chRes = await fetch(
        'https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true',
        {
          headers: { Authorization: `Bearer ${tokenJson.access_token}` },
        },
      );
      const chJson = (await chRes.json()) as {
        items?: Array<{
          id?: string;
          snippet?: {
            title?: string;
            customUrl?: string;
            thumbnails?: { default?: { url?: string } };
          };
          statistics?: { subscriberCount?: string };
        }>;
      };

      const firstChannel = chJson.items?.[0];
      const profile: ConnectedYouTubeProfile = {
        channelId: firstChannel?.id || 'connected-google-account',
        title: firstChannel?.snippet?.title || 'Connected YouTube Account',
        handle: firstChannel?.snippet?.customUrl ?? null,
        thumbnailUrl: firstChannel?.snippet?.thumbnails?.default?.url ?? null,
        subscriberCount: firstChannel?.statistics?.subscriberCount ?? null,
        grantedScopes: (tokenJson.scope || '').split(/\s+/).filter(Boolean),
        connectedAtIso: new Date().toISOString(),
      };

      const sessionToken =
        stateEntry.sessionToken && sessions.has(stateEntry.sessionToken)
          ? stateEntry.sessionToken
          : crypto.randomBytes(32).toString('hex');

      const existing = sessions.get(sessionToken) ?? { createdAt: Date.now() };
      existing.youtube = {
        accessToken: tokenJson.access_token,
        refreshToken: tokenJson.refresh_token,
        expiresAt: Date.now() + (tokenJson.expires_in ?? 3600) * 1000,
        profile,
      };
      sessions.set(sessionToken, existing);

      res.send(
        renderPopupCallbackHtml(
          {
            type: 'OAUTH_AUTH_SUCCESS',
            provider: 'youtube',
            sessionToken,
            profile,
          },
          'YouTube connected! Returning to TGK STUDIO...',
        ),
      );
    } catch {
      res.status(500).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'youtube', error: 'Network error while connecting YouTube.' },
          'Network error while connecting YouTube. Please try again.',
        ),
      );
    }
  };

  app.get(['/auth/youtube/callback', '/auth/youtube/callback/'], handleYouTubeCallback);

  app.get('/api/youtube/broadcasts', async (req: Request, res: Response) => {
    const token = extractBearerToken(req);
    const yt = token ? sessions.get(token)?.youtube : undefined;
    if (!yt) {
      res.status(401).json({ error: 'Not signed in with YouTube.' });
      return;
    }

    try {
      const apiRes = await fetch(
        'https://www.googleapis.com/youtube/v3/liveBroadcasts?part=snippet,status,contentDetails&mine=true&maxResults=10',
        { headers: { Authorization: `Bearer ${yt.accessToken}` } },
      );
      const data = await apiRes.json();
      if (!apiRes.ok) {
        res.status(apiRes.status).json({
          error: 'YouTube Live API returned an error. Confirm live streaming is enabled on your YouTube channel.',
        });
        return;
      }
      res.json(data);
    } catch {
      res.status(502).json({ error: 'Unable to reach YouTube Live Streaming API.' });
    }
  });

  app.post('/api/auth/youtube/disconnect', (req: Request, res: Response) => {
    const token = extractBearerToken(req);
    if (token && sessions.has(token)) {
      const rec = sessions.get(token)!;
      delete rec.youtube;
    }
    res.json({ disconnected: true, provider: 'youtube' });
  });

  // ────────────────────────── FACEBOOK OAUTH 2.0 ──────────────────────────
  app.get('/api/auth/facebook/url', (req: Request, res: Response) => {
    pruneExpired();
    const baseUrl = getBaseAppUrl();
    const redirectUri = `${baseUrl}/auth/facebook/callback`;

    if (!isFacebookConfigured()) {
      res.status(200).json({
        configured: false,
        provider: 'facebook',
        error:
          'Facebook App credentials are not configured yet. Add FACEBOOK_APP_ID and FACEBOOK_APP_SECRET in AI Studio Secrets.',
        redirectUri,
        requiredEnvVars: ['FACEBOOK_APP_ID', 'FACEBOOK_APP_SECRET'],
      });
      return;
    }

    const scopeMode = req.query.scopeMode === 'basic' ? 'basic' : 'live';
    const scopes =
      scopeMode === 'basic'
        ? ['public_profile']
        : [
            'public_profile',
            'pages_show_list',
            'pages_read_engagement',
            'pages_manage_posts',
            'publish_video',
          ];

    const state = crypto.randomBytes(24).toString('hex');
    pendingStates.set(state, {
      provider: 'facebook',
      createdAt: Date.now(),
      sessionToken: extractBearerToken(req),
    });

    const params = new URLSearchParams({
      client_id: process.env.FACEBOOK_APP_ID!.trim(),
      redirect_uri: redirectUri,
      response_type: 'code',
      scope: scopes.join(','),
      state,
    });

    res.json({
      configured: true,
      url: `https://www.facebook.com/v21.0/dialog/oauth?${params.toString()}`,
      redirectUri,
      scopes,
    });
  });

  const handleFacebookCallback = async (req: Request, res: Response) => {
    pruneExpired();
    const code = typeof req.query.code === 'string' ? req.query.code : '';
    const state = typeof req.query.state === 'string' ? req.query.state : '';
    const oauthError = typeof req.query.error === 'string' ? req.query.error : '';

    if (oauthError) {
      res.status(400).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'facebook', error: `Facebook login cancelled (${oauthError}).` },
          'Facebook login was cancelled. You can close this window.',
        ),
      );
      return;
    }

    const stateEntry = state ? pendingStates.get(state) : undefined;
    if (!stateEntry || stateEntry.provider !== 'facebook' || !code) {
      res.status(400).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'facebook', error: 'Invalid or expired Facebook OAuth state.' },
          'Invalid or expired login request. Please try again from TGK STUDIO.',
        ),
      );
      return;
    }
    pendingStates.delete(state);

    if (!isFacebookConfigured()) {
      res.status(503).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'facebook', error: 'Facebook App secrets are missing on server.' },
          'Facebook App credentials are not configured on the server.',
        ),
      );
      return;
    }

    try {
      const redirectUri = `${getBaseAppUrl()}/auth/facebook/callback`;
      const tokenParams = new URLSearchParams({
        client_id: process.env.FACEBOOK_APP_ID!.trim(),
        client_secret: process.env.FACEBOOK_APP_SECRET!.trim(),
        redirect_uri: redirectUri,
        code,
      });

      const tokenRes = await fetch(
        `https://graph.facebook.com/v21.0/oauth/access_token?${tokenParams.toString()}`,
      );
      const tokenJson = (await tokenRes.json()) as {
        access_token?: string;
        expires_in?: number;
        error?: { message?: string };
      };

      if (!tokenRes.ok || !tokenJson.access_token) {
        res.status(400).send(
          renderPopupCallbackHtml(
            {
              type: 'OAUTH_AUTH_ERROR',
              provider: 'facebook',
              error: tokenJson.error?.message || 'Facebook token exchange failed.',
            },
            'Could not complete Facebook authorization. Check Valid OAuth Redirect URIs in Meta Dashboard.',
          ),
        );
        return;
      }

      const authHeader = { Authorization: `Bearer ${tokenJson.access_token}` };
      const [meRes, pagesRes, permsRes] = await Promise.all([
        fetch('https://graph.facebook.com/v21.0/me?fields=id,name,picture.type(small)', {
          headers: authHeader,
        }),
        fetch('https://graph.facebook.com/v21.0/me/accounts?fields=id,name,fan_count,tasks', {
          headers: authHeader,
        }),
        fetch('https://graph.facebook.com/v21.0/me/permissions', {
          headers: authHeader,
        }),
      ]);

      const meJson = (await meRes.json()) as {
        id?: string;
        name?: string;
        picture?: { data?: { url?: string } };
      };
      const pagesJson = (await pagesRes.json()) as {
        data?: Array<{ id: string; name: string; fan_count?: number; tasks?: string[] }>;
      };
      const permsJson = (await permsRes.json()) as {
        data?: Array<{ permission: string; status: string }>;
      };

      const grantedScopes = (permsJson.data || [])
        .filter((p) => p.status === 'granted')
        .map((p) => p.permission);

      const pages: ConnectedFacebookPage[] = (pagesJson.data || []).map((p) => ({
        id: p.id,
        name: p.name,
        fanCount: typeof p.fan_count === 'number' ? p.fan_count : null,
        canPublishLive:
          grantedScopes.includes('publish_video') ||
          Boolean(p.tasks?.includes('CREATE_CONTENT')),
      }));

      const profile: ConnectedFacebookProfile = {
        userId: meJson.id || 'facebook-user',
        name: meJson.name || 'Connected Facebook Account',
        pictureUrl: meJson.picture?.data?.url ?? null,
        pages,
        grantedScopes,
        connectedAtIso: new Date().toISOString(),
      };

      const sessionToken =
        stateEntry.sessionToken && sessions.has(stateEntry.sessionToken)
          ? stateEntry.sessionToken
          : crypto.randomBytes(32).toString('hex');

      const existing = sessions.get(sessionToken) ?? { createdAt: Date.now() };
      existing.facebook = {
        accessToken: tokenJson.access_token,
        expiresAt: Date.now() + (tokenJson.expires_in ?? 3600) * 1000,
        profile,
      };
      sessions.set(sessionToken, existing);

      res.send(
        renderPopupCallbackHtml(
          {
            type: 'OAUTH_AUTH_SUCCESS',
            provider: 'facebook',
            sessionToken,
            profile,
          },
          'Facebook connected! Returning to TGK STUDIO...',
        ),
      );
    } catch {
      res.status(500).send(
        renderPopupCallbackHtml(
          { type: 'OAUTH_AUTH_ERROR', provider: 'facebook', error: 'Network error while connecting Facebook.' },
          'Network error while connecting Facebook. Please try again.',
        ),
      );
    }
  };

  app.get(['/auth/facebook/callback', '/auth/facebook/callback/'], handleFacebookCallback);

  app.post('/api/auth/facebook/disconnect', (req: Request, res: Response) => {
    const token = extractBearerToken(req);
    if (token && sessions.has(token)) {
      const rec = sessions.get(token)!;
      delete rec.facebook;
    }
    res.json({ disconnected: true, provider: 'facebook' });
  });

  // ────────────────────────── AUTH: REGISTER / LOGIN / ME ──────────────────────────
  app.post('/api/auth/register', async (req: Request, res: Response) => {
    const prisma = getPrismaClient();
    const { email, password, name } = req.body as {
      email?: string;
      password?: string;
      name?: string;
    };
    if (!email || !password) {
      res.status(400).json({ error: 'Email and password are required.' });
      return;
    }
    try {
      const existing = await prisma.user.findUnique({ where: { email } });
      if (existing) {
        res.status(409).json({ error: 'Email already registered.' });
        return;
      }
      const user = await prisma.user.create({
        data: {
          email,
          passwordHash: hashPassword(password),
          name: name ?? null,
        },
      });
      const token = signToken(user.id, user.email);
      res.json({ token, user: { id: user.id, email: user.email, name: user.name } });
    } catch (err) {
      res.status(500).json({ error: 'Registration failed.' });
    }
  });

  app.post('/api/auth/login', async (req: Request, res: Response) => {
    const prisma = getPrismaClient();
    const { email, password } = req.body as { email?: string; password?: string };
    if (!email || !password) {
      res.status(400).json({ error: 'Email and password are required.' });
      return;
    }
    try {
      const user = await prisma.user.findUnique({ where: { email } });
      if (!user || !comparePassword(password, user.passwordHash)) {
        res.status(401).json({ error: 'Invalid email or password.' });
        return;
      }
      const token = signToken(user.id, user.email);
      res.json({ token, user: { id: user.id, email: user.email, name: user.name } });
    } catch {
      res.status(500).json({ error: 'Login failed.' });
    }
  });

  app.get('/api/auth/me', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      const user = await prisma.user.findUnique({
        where: { id: req.user!.id },
        select: { id: true, email: true, name: true, avatarUrl: true, createdAt: true },
      });
      if (!user) {
        res.status(404).json({ error: 'User not found.' });
        return;
      }
      res.json({ user });
    } catch {
      res.status(500).json({ error: 'Failed to fetch user.' });
    }
  });

  // ────────────────────────── STREAMS API ──────────────────────────
  app.post('/api/streams', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    const { title, description, platform, privacy, rtmpUrl } = req.body as {
      title?: string;
      description?: string;
      platform?: string;
      privacy?: string;
      rtmpUrl?: string;
    };
    if (!title) {
      res.status(400).json({ error: 'Stream title is required.' });
      return;
    }
    try {
      const streamKey = crypto.randomBytes(16).toString('hex');
      const stream = await prisma.stream.create({
        data: {
          title,
          description: description ?? null,
          streamKey,
          platform: platform ?? 'YOUTUBE',
          status: 'OFFLINE',
          privacy: privacy ?? 'PUBLIC',
          rtmpUrl: rtmpUrl ?? null,
          userId: req.user!.id,
        },
      });
      res.json({ stream });
    } catch {
      res.status(500).json({ error: 'Failed to create stream.' });
    }
  });

  app.get('/api/streams', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      const streams = await prisma.stream.findMany({
        where: { userId: req.user!.id },
        orderBy: { createdAt: 'desc' },
        include: {
          _count: { select: { chatMessages: true, recordings: true } },
        },
      });
      res.json({ streams });
    } catch {
      res.status(500).json({ error: 'Failed to fetch streams.' });
    }
  });

  app.get('/api/streams/:id', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      const stream = await prisma.stream.findFirst({
        where: { id: req.params.id, userId: req.user!.id },
        include: {
          recordings: { orderBy: { createdAt: 'desc' } },
          chatMessages: {
            orderBy: { createdAt: 'desc' },
            take: 50,
          },
        },
      });
      if (!stream) {
        res.status(404).json({ error: 'Stream not found.' });
        return;
      }
      res.json({ stream });
    } catch {
      res.status(500).json({ error: 'Failed to fetch stream.' });
    }
  });

  app.delete('/api/streams/:id', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      await prisma.stream.delete({
        where: { id: req.params.id, userId: req.user!.id },
      });
      res.json({ deleted: true });
    } catch {
      res.status(500).json({ error: 'Failed to delete stream.' });
    }
  });

  app.patch('/api/streams/:id/status', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    const { status, viewerCount } = req.body as { status?: string; viewerCount?: number };
    if (!status) {
      res.status(400).json({ error: 'Status is required.' });
      return;
    }
    try {
      const stream = await prisma.stream.update({
        where: { id: req.params.id, userId: req.user!.id },
        data: {
          status,
          ...(status === 'LIVE' ? { startedAt: new Date() } : {}),
          ...(status === 'ENDED' ? { endedAt: new Date() } : {}),
          ...(viewerCount !== undefined ? { viewerCount } : {}),
        },
      });
      res.json({ stream });
    } catch {
      res.status(500).json({ error: 'Failed to update stream status.' });
    }
  });

  // ────────────────────────── RECORDINGS API ──────────────────────────
  app.get('/api/recordings', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      const recordings = await prisma.recording.findMany({
        where: { userId: req.user!.id },
        orderBy: { createdAt: 'desc' },
        include: { stream: { select: { id: true, title: true } } },
      });
      res.json({ recordings });
    } catch {
      res.status(500).json({ error: 'Failed to fetch recordings.' });
    }
  });

  app.post('/api/recordings', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    const { title, filePath, fileSize, durationSec, mimeType, blobUrl, streamId } = req.body as {
      title?: string;
      filePath?: string;
      fileSize?: number;
      durationSec?: number;
      mimeType?: string;
      blobUrl?: string;
      streamId?: string;
    };
    if (!title || !filePath) {
      res.status(400).json({ error: 'Title and filePath are required.' });
      return;
    }
    try {
      const recording = await prisma.recording.create({
        data: {
          title,
          filePath,
          fileSize: fileSize ?? null,
          durationSec: durationSec ?? null,
          mimeType: mimeType ?? null,
          blobUrl: blobUrl ?? null,
          streamId: streamId ?? null,
          userId: req.user!.id,
        },
      });
      res.json({ recording });
    } catch {
      res.status(500).json({ error: 'Failed to create recording.' });
    }
  });

  // ────────────────────────── CHAT API ──────────────────────────
  app.get('/api/chats/:streamId', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    try {
      const messages = await prisma.chatMessage.findMany({
        where: { streamId: req.params.streamId },
        orderBy: { createdAt: 'asc' },
        take: 100,
        include: { user: { select: { id: true, name: true, avatarUrl: true } } },
      });
      res.json({ messages });
    } catch {
      res.status(500).json({ error: 'Failed to fetch chat messages.' });
    }
  });

  app.post('/api/chats/:streamId', authMiddleware, async (req: AuthenticatedRequest, res: Response) => {
    const prisma = getPrismaClient();
    const { message, senderName } = req.body as { message?: string; senderName?: string };
    if (!message) {
      res.status(400).json({ error: 'Message is required.' });
      return;
    }
    try {
      const chatMessage = await prisma.chatMessage.create({
        data: {
          message,
          senderName: senderName ?? req.user!.email,
          userId: req.user!.id,
          streamId: req.params.streamId,
        },
        include: { user: { select: { id: true, name: true, avatarUrl: true } } },
      });
      res.json({ message: chatMessage });
    } catch {
      res.status(500).json({ error: 'Failed to send chat message.' });
    }
  });

  // Mount Vite dev server in development, or serve built dist/ in production
  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        allowedHosts: true,
        hmr: process.env.DISABLE_HMR !== 'true',
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(process.cwd(), 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      const indexFile = path.join(distDir, 'index.html');
      if (fs.existsSync(indexFile)) {
        res.sendFile(indexFile);
      } else {
        res.status(404).send('Build output not found. Run npm run build first.');
      }
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`[TGK STUDIO] Server listening on http://${HOST}:${PORT}`);
  });
}

createServer().catch((err) => {
  console.error('[TGK STUDIO] Fatal server boot error:', err);
  process.exit(1);
});

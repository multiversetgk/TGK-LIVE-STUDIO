import test from 'node:test';
import assert from 'node:assert/strict';
import {
  OFFICIAL_PLATFORM_API_REQUIREMENTS,
  buildFallbackCallbackUrls,
  isTrustedOAuthMessageOrigin,
} from './platformAuth';

test('OFFICIAL_PLATFORM_API_REQUIREMENTS includes accurate YouTube Data API v3 and Meta Live Video API scopes', () => {
  const yt = OFFICIAL_PLATFORM_API_REQUIREMENTS.find((r) => r.provider === 'youtube');
  const fb = OFFICIAL_PLATFORM_API_REQUIREMENTS.find((r) => r.provider === 'facebook');

  assert.ok(yt);
  assert.ok(fb);
  assert.ok(yt.apisToEnable.some((a) => a.includes('YouTube Data API v3')));
  assert.ok(
    yt.requiredScopes.some((s) => s.scope === 'https://www.googleapis.com/auth/youtube'),
  );
  assert.ok(
    yt.requiredScopes.some(
      (s) => s.scope === 'https://www.googleapis.com/auth/youtube.force-ssl',
    ),
  );
  assert.deepEqual(
    yt.requiredEnvSecrets.map((s) => s.key),
    ['YOUTUBE_CLIENT_ID', 'YOUTUBE_CLIENT_SECRET'],
  );

  assert.ok(fb.requiredScopes.some((s) => s.scope === 'publish_video'));
  assert.ok(fb.requiredScopes.some((s) => s.scope === 'pages_manage_posts'));
  assert.ok(fb.requiredScopes.some((s) => s.scope === 'pages_read_engagement'));
  assert.ok(fb.requiredScopes.some((s) => s.scope === 'pages_show_list'));
  assert.deepEqual(
    fb.requiredEnvSecrets.map((s) => s.key),
    ['FACEBOOK_APP_ID', 'FACEBOOK_APP_SECRET'],
  );
});

test('isTrustedOAuthMessageOrigin accepts same-origin, localhost, and .run.app while rejecting untrusted hosts', () => {
  assert.equal(
    isTrustedOAuthMessageOrigin('https://ais-dev-abc.asia-northeast1.run.app', 'https://ais-dev-abc.asia-northeast1.run.app'),
    true,
  );
  assert.equal(
    isTrustedOAuthMessageOrigin('http://localhost:3000', 'http://localhost:3000'),
    true,
  );
  assert.equal(
    isTrustedOAuthMessageOrigin('https://evil.example.com', 'https://ais-dev-abc.asia-northeast1.run.app'),
    false,
  );
  assert.equal(isTrustedOAuthMessageOrigin('', 'http://localhost:3000'), false);
});

test('buildFallbackCallbackUrls trims trailing slashes cleanly', () => {
  const urls = buildFallbackCallbackUrls('https://app.example.run.app///');
  assert.equal(urls.youtube, 'https://app.example.run.app/auth/youtube/callback');
  assert.equal(urls.facebook, 'https://app.example.run.app/auth/facebook/callback');
});

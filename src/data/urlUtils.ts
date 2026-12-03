const URL_REGEX = /https?:\/\/[^\s<>"]+/i;

export function normalizeUrl(raw: string): string | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;

  let withScheme: string;
  if (/^https?:\/\//i.test(trimmed)) {
    withScheme = trimmed;
  } else if (trimmed.includes('://')) {
    return null;
  } else {
    withScheme = `https://${trimmed}`;
  }

  try {
    const parsed = new URL(withScheme);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
      return null;
    }
    const host = parsed.hostname;
    if (!host || (!host.includes('.') && host !== 'localhost')) {
      return null;
    }
    return withScheme;
  } catch {
    return null;
  }
}

export function extractFirstUrl(text: string | null | undefined): string | null {
  if (!text || !text.trim()) return null;
  const trimmed = text.trim();
  const match = URL_REGEX.exec(trimmed)?.[0]?.replace(/[.,)\];!]+$/, '');
  if (match) {
    return normalizeUrl(match);
  }
  return normalizeUrl(trimmed);
}

export function displayLabel(url: string): string {
  try {
    const parsed = new URL(url);
    const path = parsed.pathname && parsed.pathname !== '/' ? parsed.pathname : '';
    return `${parsed.host}${path}`;
  } catch {
    return url.replace(/^https?:\/\//i, '');
  }
}

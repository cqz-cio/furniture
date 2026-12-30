// Only trusted build settings determine browser destinations. Private API ports are never exposed.
type Channel = 'live' | 'exercise' | 'lab'
type Origins = {
  publicEn?: string
  publicZh?: string
  previewEn?: string
  previewZh?: string
  wordpress?: string
}

const checked = (value: string | undefined) => {
  if (!value || !/^https:\/\/[a-z0-9.-]+(?::[0-9]{1,5})?\/?$/i.test(value)) return ''
  try {
    const url = new URL(value)
    const name = url.hostname
    if (
      !/^(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/.test(name) ||
      name.endsWith('.localhost') ||
      name.endsWith('.local') ||
      url.port === '0'
    )
      return ''
    return url.origin
  } catch {
    return ''
  }
}

export function resolveOrigins(
  host: string,
  mode: Channel,
  lab: boolean,
  raw: Origins
): Required<Origins> {
  const exercise = mode === 'exercise'
  const local =
    lab && (mode === 'lab' || exercise) && (host === '127.0.0.1' || host === '127.0.0.2')
  const pick = (key: keyof Origins, port: number) =>
    local && !raw[key] ? 'http://' + host + ':' + port : checked(raw[key])
  const out = {
    publicEn: pick('publicEn', exercise ? 9086 : 8976),
    publicZh: pick('publicZh', exercise ? 9087 : 8977),
    previewEn: pick('previewEn', exercise ? 8976 : 8876),
    previewZh: pick('previewZh', exercise ? 8977 : 8877),
    wordpress: pick('wordpress', 8795)
  }
  const counts = Object.values(out)
  for (const k of Object.keys(out) as (keyof Origins)[]) {
    if (counts.filter((origin) => origin === out[k]).length > 1) out[k] = ''
  }
  return out
}

const env = import.meta.env
const targets = resolveOrigins(
  window.location.hostname,
  env.VITE_PACKAGING_CHANNEL || 'lab',
  env.VITE_PACKAGING_LAB === 'true',
  {
    publicEn: env.VITE_PACKAGING_STORE_EN,
    publicZh: env.VITE_PACKAGING_STORE_ZH,
    previewEn: env.VITE_PACKAGING_PREVIEW_EN,
    previewZh: env.VITE_PACKAGING_PREVIEW_ZH,
    wordpress: env.VITE_PACKAGING_WORDPRESS
  }
)

export const storefrontOrigin = (locale: string, published: boolean) => {
  if (locale !== 'zh-CN' && locale !== 'en') return ''
  return published
    ? locale === 'en'
      ? targets.publicEn
      : targets.publicZh
    : locale === 'en'
      ? targets.previewEn
      : targets.previewZh
}

export const storefrontUrl = (lang: string, published: boolean, path: string) => {
  const origin = storefrontOrigin(lang, published)
  if (!origin || !/^\/(?!\/)[a-z0-9/_-]+\/$/.test(path)) return ''
  return origin + path
}
export const wordpressUrl =
  targets.wordpress && targets.wordpress + '/wp-admin/edit.php?post_type=tg_article&page=tg-studio'
export const previewImage = (key: string) =>
  targets.previewZh && /^[a-zA-Z0-9_-]+$/.test(key)
    ? targets.previewZh + '/media/' + encodeURIComponent(key) + '.webp'
    : ''

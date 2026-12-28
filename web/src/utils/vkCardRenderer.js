import { stripTeamSuffix } from './matchPresentation'

const W = 1080
const P = 48
const C = {
  ink: '#15171e',
  night: '#20232d',
  gold: '#ffce26',
  bg: '#eef0f4',
  paper: '#ffffff',
  accent: '#fff5d5',
  muted: '#565e6e',
  line: '#e2e5ea',
  brand: '#263d75',
  danger: '#a11a2e',
  success: '#136145',
  light: '#d5d9e2',
}
const TEAM_COLORS = ['#16754d', '#cb4123', '#3b4ebc', '#9c2751', '#157398',
  '#b12b32', '#6949ac', '#92521c', '#265da5', '#11736f']
const HEAD = "'Oswald', 'Arial Narrow', 'Arial', sans-serif"
const BODY = "'Golos Text', 'Arial', sans-serif"

function setFont(ctx, size, weight = 500, display = false) {
  ctx.font = weight + ' ' + size + 'px ' + (display ? HEAD : BODY)
}

function unique(values) {
  return [...new Set(values.filter(Boolean).map(String))].join(' · ')
}

function contextLabel(data) {
  return unique([data.competition, data.season])
}

function currentUrl(data) {
  if (data.url) return data.url
  return typeof window !== 'undefined' ? window.location.href : ''
}

function parseDate(value) {
  if (!value) return null
  const date = new Date(value)
  return Number.isFinite(date.getTime()) ? date : null
}

function dateLabel(value, options) {
  const date = parseDate(value)
  if (!date) return ''
  return new Intl.DateTimeFormat('ru-RU', { ...options, timeZone: 'Europe/Moscow' }).format(date)
}

function dateTime(value) {
  if (!parseDate(value)) return 'Дата не указана'
  return dateLabel(value, { day: '2-digit', month: '2-digit', year: 'numeric' })
    + ', ' + dateLabel(value, { hour: '2-digit', minute: '2-digit' }) + ' МСК'
}

function difference(row) {
  let value = row.goalDifference
  if (typeof value !== 'number') {
    if (typeof row.goalsFor === 'number' && typeof row.goalsAgainst === 'number') {
      value = row.goalsFor - row.goalsAgainst
    } else {
      return '—'
    }
  }
  return value > 0 ? '+' + value : String(value)
}

function stat(value) {
  return value === null || value === undefined || value === '' ? '—' : String(value)
}

function standingRows(data) {
  return (data.standings || []).map((row, index) => ({
    ...row,
    position: row.position ?? index + 1,
    name: row.teamName || 'Команда',
    id: row.teamId ?? index,
    logo: row.teamLogoDataUrl || '',
  }))
}

function playoffCutoff(data) {
  const count = Number(data.playoffPlaces || 0)
  const length = (data.standings || []).length
  return count >= 2 && count <= length ? count : 0
}

function tourTitle(data) {
  const tour = data.tour || {}
  return tour.name || (tour.roundNumber ? 'Тур ' + tour.roundNumber : 'Тур')
}

function logoFor(data, id) {
  const logos = data.logos
  if (logos instanceof Map) {
    if (logos.has(id)) return logos.get(id) || ''
    for (const [key, value] of logos) {
      if (String(key) === String(id)) return value || ''
    }
    return ''
  }
  return logos?.[id] || ''
}

function matchInfo(match = {}) {
  const protocol = match.protocol || match
  const status = String(protocol.status || match.scheduleStatus || '').toUpperCase()
  const schedule = String(match.scheduleStatus || '').toUpperCase()
  const cancelled = schedule === 'CANCELLED'
  const hasScore = !cancelled
    && ['LIVE', 'FINISHED', 'VERIFIED'].includes(status)
    && Number.isInteger(protocol.homeScore) && Number.isInteger(protocol.awayScore)
  const labels = {
    LIVE: 'Матч идет',
    FINISHED: 'Матч завершен',
    VERIFIED: 'Протокол подтвержден',
    LINEUPS_SUBMITTED: 'Матч запланирован',
    SCHEDULED: 'Матч запланирован',
  }
  let label = labels[status] || 'Матч запланирован'
  if (cancelled) label = 'Матч отменён'
  else if (schedule === 'TECHNICAL_RESULT' || protocol.homeTechnicalDefeat || protocol.awayTechnicalDefeat) {
    label = 'Технический результат'
  } else if (schedule === 'RESCHEDULED' && !hasScore) label = 'Матч перенесён'

  return {
    status,
    cancelled,
    hasScore,
    label,
    score: hasScore ? protocol.homeScore + ' : ' + protocol.awayScore : 'VS',
  }
}

function tourMatches(data) {
  return (data.tour?.matches || []).map(match => ({
    ...match,
    home: {
      id: match.homeTeamId,
      name: match.homeTeamName || 'Команда не определена',
      logo: match.homeTeamLogoDataUrl || logoFor(data, match.homeTeamId),
    },
    away: {
      id: match.awayTeamId,
      name: match.awayTeamName || 'Команда не определена',
      logo: match.awayTeamLogoDataUrl || logoFor(data, match.awayTeamId),
    },
    info: matchInfo(match),
  }))
}

function matchTeams(data) {
  const match = data.match || {}
  return {
    home: {
      id: match.homeTeam?.id,
      name: match.homeTeam?.name || 'Команда не определена',
      logo: match.homeTeam?.logoDataUrl || '',
    },
    away: {
      id: match.awayTeam?.id,
      name: match.awayTeam?.name || 'Команда не определена',
      logo: match.awayTeam?.logoDataUrl || '',
    },
  }
}

function matchGoals(data) {
  const match = data.match || {}
  const protocol = match.protocol
  const result = { home: [], away: [] }
  if (!protocol || !['LIVE', 'FINISHED', 'VERIFIED'].includes(protocol.status)) return result

  const events = [...(protocol.events || [])]
    .filter(event => ['GOAL', 'PENALTY_GOAL', 'OWN_GOAL'].includes(event?.eventType))
    .sort((a, b) => (a.minute || 0) - (b.minute || 0)
      || (a.extraMinute || 0) - (b.extraMinute || 0)
      || (a.sortOrder || 0) - (b.sortOrder || 0))

  for (const event of events) {
    const side = String(event.teamId) === String(match.homeTeam?.id) ? 'home'
      : String(event.teamId) === String(match.awayTeam?.id) ? 'away' : ''
    if (!side) continue
    const team = match[side + 'Team']
    const lineup = match[side + 'Lineup']
    const name = stripTeamSuffix(event.playerName, team?.shortName, team?.name, lineup?.teamName) || 'Автор не указан'
    let minute = ''
    if (Number.isFinite(event.minute) && event.minute > 0) {
      minute = ' ' + event.minute + (event.extraMinute ? '+' + event.extraMinute : '') + "'"
    }
    const kind = event.eventType === 'OWN_GOAL' ? ' (автогол)'
      : event.eventType === 'PENALTY_GOAL' ? ' (пен.)' : ''
    result[side].push(name + minute + kind)
  }
  return result
}

function post(lines, data) {
  return [...lines, '', currentUrl(data)].join('\n').trim()
}

export function formatStandingsVkText(data = {}) {
  const lines = ['Футбол Богородск', 'Турнирная таблица' + (contextLabel(data) ? ' — ' + contextLabel(data) : ''), '']
  const rows = standingRows(data)
  for (const row of rows) {
    lines.push(row.position + '. ' + row.name + ' — ' + stat(row.points) + ' очк.'
      + ' (И ' + stat(row.matchesPlayed) + ', В ' + stat(row.wins) + ', Н ' + stat(row.draws)
      + ', П ' + stat(row.losses) + ', РМ ' + difference(row) + ')')
  }
  if (!rows.length) lines.push('Таблица пока пуста.')
  return post(lines, data)
}

export function formatTourVkText(data = {}) {
  const matches = tourMatches(data)
  const complete = matches.length > 0 && matches.every(match => ['FINISHED', 'VERIFIED'].includes(match.info.status) && match.info.hasScore)
  const lines = ['Футбол Богородск', (complete ? 'Результаты: ' : '') + tourTitle(data)
    + (contextLabel(data) ? ' — ' + contextLabel(data) : ''), '']
  for (const match of matches) {
    const info = match.info
    let line = match.home.name + ' — ' + match.away.name
    if (info.hasScore) {
      line += ' ' + info.score
      if (info.status === 'LIVE') line += ' (матч идет)'
      else if (info.label === 'Технический результат') line += ' (технический результат)'
    } else {
      line += ' — ' + dateTime(match.kickoffAt)
      if (info.cancelled || match.scheduleStatus === 'RESCHEDULED') line += ' (' + info.label.toLowerCase() + ')'
    }
    lines.push(line)
  }
  if (!matches.length) lines.push('В этом туре пока нет назначенных матчей.')
  return post(lines, data)
}

export function formatMatchVkText(data = {}) {
  const match = data.match || {}
  const { home, away } = matchTeams(data)
  const info = matchInfo(match)
  const heading = unique([data.competition, match.seasonName, match.tourName])
  const lines = ['Футбол Богородск']
  if (heading) lines.push(heading)
  lines.push('', home.name + ' ' + (info.hasScore ? info.score : '—') + ' ' + away.name)
  lines.push(unique([dateTime(match.kickoffAt), info.label]))
  if (match.venue?.name) lines.push(match.venue.name)
  const goals = matchGoals(data)
  if (goals.home.length || goals.away.length) {
    lines.push('', 'Голы:')
    if (goals.home.length) lines.push(home.name + ': ' + goals.home.join(', '))
    if (goals.away.length) lines.push(away.name + ': ' + goals.away.join(', '))
  }
  return post(lines, data)
}

async function loadFonts() {
  const fonts = document.fonts
  if (!fonts) return
  try {
    if (typeof fonts.load === 'function') {
      const sample = 'ФУТБОЛ БОГОРОДСК 0123456789 VS'
      await Promise.all([
        fonts.load("700 48px 'Oswald'", sample),
        fonts.load("500 28px 'Oswald'", sample),
        fonts.load("400 24px 'Golos Text'", sample),
        fonts.load("600 24px 'Golos Text'", sample),
      ])
    }
    await fonts.ready
  } catch {
    // Canvas uses the fallback fonts if web fonts cannot be loaded.
  }
}

function loadLogo(src) {
  if (!src || typeof src !== 'string') return Promise.resolve(null)
  return new Promise(resolve => {
    const image = new Image()
    let settled = false
    const finish = value => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      image.onload = null
      image.onerror = null
      resolve(value)
    }
    const timer = setTimeout(() => finish(null), 4000)
    image.onerror = () => finish(null)
    image.onload = () => {
      try {
        if (!image.naturalWidth || !image.naturalHeight) return finish(null)
        // Reject images that would prevent exporting the whole card.
        const probe = document.createElement('canvas')
        probe.width = 1
        probe.height = 1
        const probeContext = probe.getContext('2d')
        probeContext.drawImage(image, 0, 0, 1, 1)
        probeContext.getImageData(0, 0, 1, 1)
        finish(image)
      } catch {
        finish(null)
      }
    }
    try {
      const url = new URL(src, window.location.href)
      if (['http:', 'https:'].includes(url.protocol) && url.origin !== window.location.origin) {
        image.crossOrigin = 'anonymous'
      }
      image.src = src
    } catch {
      finish(null)
    }
  })
}

async function prepare(teams) {
  const sources = [...new Set(teams.map(team => team.logo).filter(Boolean))]
  const [, images] = await Promise.all([loadFonts(), Promise.all(sources.map(loadLogo))])
  const logos = new Map(sources.map((src, index) => [src, images[index]]))
  const canvas = document.createElement('canvas')
  canvas.width = W
  canvas.height = 1
  const ctx = canvas.getContext('2d')
  if (!ctx) throw new Error('Браузер не поддерживает создание изображения')
  return { canvas, ctx, logos }
}

function wrap(ctx, value, maxWidth, size, weight = 500, display = false) {
  setFont(ctx, size, weight, display)
  const words = String(value ?? '').trim().split(/\s+/).filter(Boolean)
  const lines = []
  let line = ''
  for (const word of words) {
    const candidate = line ? line + ' ' + word : word
    if (ctx.measureText(candidate).width <= maxWidth) {
      line = candidate
      continue
    }
    if (line) {
      lines.push(line)
      line = ''
    }
    if (ctx.measureText(word).width <= maxWidth) {
      line = word
      continue
    }
    for (const char of Array.from(word)) {
      if (line && ctx.measureText(line + char).width > maxWidth) {
        lines.push(line)
        line = char
      } else {
        line += char
      }
    }
  }
  if (line) lines.push(line)
  return lines.length ? lines : ['']
}

function text(ctx, value, x, y, options = {}) {
  const { size = 24, weight = 500, display = false, color = C.ink, align = 'left' } = options
  setFont(ctx, size, weight, display)
  ctx.fillStyle = color
  ctx.textAlign = align
  ctx.textBaseline = 'middle'
  ctx.fillText(String(value ?? ''), x, y)
}

function rect(ctx, x, y, width, height, color) {
  ctx.fillStyle = color
  ctx.fillRect(x, y, width, height)
}

function drawTeam(ctx, team, logos, cx, cy, size) {
  const image = team.logo ? logos.get(team.logo) : null
  if (image) {
    const scale = Math.min(size / image.naturalWidth, size / image.naturalHeight)
    const width = image.naturalWidth * scale
    const height = image.naturalHeight * scale
    ctx.drawImage(image, cx - width / 2, cy - height / 2, width, height)
    return
  }
  const numericId = Number(team.id)
  const color = Number.isInteger(numericId)
    ? TEAM_COLORS[((numericId % TEAM_COLORS.length) + TEAM_COLORS.length) % TEAM_COLORS.length]
    : C.brand
  const words = String(team.name || '').match(/[\p{L}\p{N}]+/gu) || []
  const initials = words.slice(0, 2).map(word => Array.from(word)[0]).join('').toUpperCase() || '?'
  ctx.beginPath()
  ctx.arc(cx, cy, size / 2, 0, Math.PI * 2)
  ctx.fillStyle = color
  ctx.fill()
  text(ctx, initials, cx, cy + size * 0.02, {
    size: Math.round(size * 0.4), weight: 700, display: true, color: '#ffffff', align: 'center',
  })
}

// Record drawing operations so the canvas can be sized to the actual content.
function createLayout(prepared) {
  const { ctx } = prepared
  const operations = []
  return {
    ...prepared,
    y: 0,
    add(fn) { operations.push(fn) },
    async finish() {
      const { canvas } = prepared
      const footerY = this.y
      const height = Math.ceil(footerY + 88)
      canvas.width = W
      canvas.height = height
      ctx.imageSmoothingEnabled = true
      ctx.imageSmoothingQuality = 'high'
      rect(ctx, 0, 0, W, height, C.bg)
      for (const operation of operations) {
        ctx.save()
        operation(ctx)
        ctx.restore()
      }
      rect(ctx, 0, footerY, W, 88, C.ink)
      rect(ctx, 0, footerY, W, 4, C.gold)
      const host = window.location.host || 'football-bg'
      const footer = host.toLowerCase().includes('football-bg') ? host : 'football-bg · ' + host
      const generated = dateLabel(new Date(), { day: '2-digit', month: '2-digit', year: 'numeric' })
      let footerSize = 22
      setFont(ctx, footerSize, 500)
      while (footerSize > 12 && ctx.measureText(footer).width > W - P * 2 - 260) {
        footerSize -= 1
        setFont(ctx, footerSize, 500)
      }
      text(ctx, footer, P, footerY + 46, { size: footerSize, weight: 500, color: '#ffffff' })
      text(ctx, generated, W - P, footerY + 46, { size: 22, color: C.light, align: 'right' })
      return new Promise((resolve, reject) => {
        canvas.toBlob(blob => {
          if (blob) resolve(blob)
          else reject(new Error('Не удалось создать PNG'))
        }, 'image/png')
      })
    },
  }
}

function header(layout, badge, title, subtitle = '') {
  const { ctx } = layout
  const badgeText = String(badge || '').toUpperCase()
  const badgeLines = badgeText ? wrap(ctx, badgeText, 420, 22, 600, true) : []
  const topHeight = Math.max(88, badgeLines.length * 27 + 32)
  layout.add(c => {
    rect(c, 0, 0, W, topHeight, C.ink)
    rect(c, P, topHeight / 2 - 17, 10, 34, C.gold)
    text(c, 'ФУТБОЛ БОГОРОДСК', P + 26, topHeight / 2, {
      size: 34, weight: 700, display: true, color: '#ffffff',
    })
    if (badgeLines.length) {
      const badgeHeight = badgeLines.length * 27 + 16
      let width = 0
      setFont(c, 22, 600, true)
      for (const line of badgeLines) width = Math.max(width, c.measureText(line).width)
      width += 32
      rect(c, W - P - width, (topHeight - badgeHeight) / 2, width, badgeHeight, C.gold)
      badgeLines.forEach((line, index) => {
        text(c, line, W - P - width / 2, (topHeight - badgeHeight) / 2 + 8 + 13.5 + index * 27, {
          size: 22, weight: 600, display: true, align: 'center',
        })
      })
    }
  })
  layout.y = topHeight + 36
  const titleLines = wrap(ctx, String(title).toUpperCase(), W - P * 2, 68, 700, true)
  const titleY = layout.y
  layout.add(c => {
    titleLines.forEach((line, index) => {
      text(c, line, P, titleY + 38 + index * 74, { size: 68, weight: 700, display: true })
    })
  })
  layout.y += titleLines.length * 74
  if (subtitle) {
    const lines = wrap(ctx, subtitle, W - P * 2, 25, 400)
    const y = layout.y + 8
    layout.add(c => lines.forEach((line, index) => {
      text(c, line, P, y + 16 + index * 34, { size: 25, color: C.muted })
    }))
    layout.y += lines.length * 34 + 8
  }
  layout.y += 28
}

function empty(layout, message) {
  const y = layout.y
  layout.add(c => {
    rect(c, P, y, W - P * 2, 140, C.paper)
    text(c, message, W / 2, y + 70, { size: 26, color: C.muted, align: 'center' })
  })
  layout.y += 172
}

export async function renderStandingsCard(data = {}) {
  const rows = standingRows(data)
  const layout = createLayout(await prepare(rows))
  const { ctx, logos } = layout
  header(layout, data.season || data.competition || '', 'Турнирная таблица',
    data.competition && data.season ? data.competition : '')

  const columns = [
    { key: 'matchesPlayed', label: 'И', x: 570 },
    { key: 'wins', label: 'В', x: 632 },
    { key: 'draws', label: 'Н', x: 694 },
    { key: 'losses', label: 'П', x: 756 },
    { key: 'goalDifference', label: 'РМ', x: 842 },
    { key: 'points', label: 'О', x: 966 },
  ]
  const cutoff = playoffCutoff(data)
  if (!rows.length) {
    empty(layout, 'Таблица пока пуста.')
    return layout.finish()
  }

  const headY = layout.y
  layout.add(c => {
    rect(c, P, headY, W - P * 2, 58, C.night)
    const opts = { size: 22, weight: 600, display: true, color: '#ffffff' }
    text(c, '#', 80, headY + 29, { ...opts, align: 'center' })
    text(c, 'КОМАНДА', 174, headY + 29, opts)
    for (const column of columns) {
      text(c, column.label, column.x, headY + 29, {
        ...opts, align: 'center', color: column.key === 'points' ? C.gold : '#ffffff',
      })
    }
  })
  layout.y += 58

  for (const row of rows) {
    const lines = wrap(ctx, row.name, 340, 25, 600)
    const height = Math.max(76, lines.length * 31 + 28)
    const y = layout.y
    const highlighted = cutoff ? row.position <= cutoff : row.position <= 3
    const relegation = Boolean(row.relegation || row.isRelegation || row.zone === 'relegation')
    layout.add(c => {
      rect(c, P, y, W - P * 2, height, highlighted ? C.accent : C.paper)
      if (highlighted || relegation) {
        rect(c, P, y, 7, height, relegation ? C.danger : cutoff ? C.success : C.gold)
      }
      const cy = y + height / 2
      text(c, row.position, 80, cy, { size: 29, weight: 600, display: true, align: 'center' })
      drawTeam(c, row, logos, 136, cy, 48)
      lines.forEach((line, index) => {
        text(c, line, 174, cy + (index - (lines.length - 1) / 2) * 31, { size: 25, weight: 600 })
      })
      for (const column of columns) {
        const points = column.key === 'points'
        if (points) rect(c, 916, y, W - P - 916, height, highlighted ? '#ffe99a' : '#f5f6f8')
        text(c, column.key === 'goalDifference' ? difference(row) : stat(row[column.key]), column.x, cy, {
          size: points ? 32 : 25,
          weight: points ? 700 : 500,
          display: points,
          align: 'center',
        })
      }
      rect(c, P, y + height - 1, W - P * 2, 1, C.line)
    })
    layout.y += height
  }

  const legendY = layout.y + 30
  layout.add(c => {
    rect(c, P, legendY - 8, 16, 16, cutoff ? C.success : C.gold)
    text(c, cutoff ? 'Зона плей-офф · 1–' + cutoff : 'Первые три места', P + 28, legendY, {
      size: 21, color: C.muted,
    })
    if (rows.some(row => row.relegation || row.isRelegation || row.zone === 'relegation')) {
      rect(c, 480, legendY - 8, 16, 16, C.danger)
      text(c, 'Зона вылета', 508, legendY, { size: 21, color: C.muted })
    }
  })
  layout.y += 64
  return layout.finish()
}

export async function renderTourCard(data = {}) {
  const matches = tourMatches(data)
  const layout = createLayout(await prepare(matches.flatMap(match => [match.home, match.away])))
  const { ctx, logos } = layout
  const complete = matches.length > 0 && matches.every(match => match.info.hasScore
    && ['FINISHED', 'VERIFIED'].includes(match.info.status))
  header(layout, data.season || data.competition || '', tourTitle(data),
    unique([data.competition, complete ? 'Результаты матчей' : 'Матчи тура']))

  if (!matches.length) {
    empty(layout, 'В этом туре пока нет назначенных матчей.')
    return layout.finish()
  }

  for (const match of matches) {
    const homeLines = wrap(ctx, match.home.name, 280, 28, 600)
    const awayLines = wrap(ctx, match.away.name, 280, 28, 600)
    const contentHeight = Math.max(112, Math.max(homeLines.length, awayLines.length) * 34 + 36)
    const height = 44 + contentHeight
    const y = layout.y
    const info = match.info
    layout.add(c => {
      rect(c, P, y, W - P * 2, height, C.paper)
      text(c, dateTime(match.kickoffAt), P + 24, y + 27, { size: 20, color: C.muted })
      text(c, info.label, W - P - 24, y + 27, {
        size: 20, weight: 600, align: 'right',
        color: info.status === 'LIVE' || info.cancelled ? C.danger : C.muted,
      })
      rect(c, P + 24, y + 44, W - P * 2 - 48, 1, C.line)
      const cy = y + 44 + contentHeight / 2
      drawTeam(c, match.home, logos, 410, cy, 64)
      drawTeam(c, match.away, logos, W - 410, cy, 64)
      homeLines.forEach((line, index) => {
        text(c, line, 362, cy + (index - (homeLines.length - 1) / 2) * 34, {
          size: 28, weight: 600, align: 'right',
        })
      })
      awayLines.forEach((line, index) => {
        text(c, line, W - 362, cy + (index - (awayLines.length - 1) / 2) * 34, {
          size: 28, weight: 600,
        })
      })
      const center = info.cancelled ? '—' : info.score
      if (info.hasScore) rect(c, W / 2 - 76, cy - 36, 152, 72, C.ink)
      text(c, center, W / 2, cy + 1, {
        size: info.hasScore ? 48 : 36,
        weight: 700,
        display: true,
        align: 'center',
        color: info.hasScore ? C.gold : C.muted,
      })
    })
    layout.y += height + 12
  }
  layout.y += 24
  return layout.finish()
}

export async function renderMatchCard(data = {}) {
  const match = data.match || {}
  const { home, away } = matchTeams(data)
  const info = matchInfo(match)
  const goals = matchGoals(data)
  const layout = createLayout(await prepare([home, away]))
  const { ctx, logos } = layout
  header(layout, data.competition || match.seasonName || '', match.tourName || 'Матч',
    data.competition ? match.seasonName || '' : '')

  const homeLines = wrap(ctx, home.name.toUpperCase(), 360, 40, 700, true)
  const awayLines = wrap(ctx, away.name.toUpperCase(), 360, 40, 700, true)
  const namesHeight = Math.max(homeLines.length, awayLines.length) * 46
  const boardY = layout.y
  const boardHeight = 110 + 156 + 28 + namesHeight + 48
  layout.add(c => {
    rect(c, P, boardY, W - P * 2, boardHeight, C.night)
    text(c, unique([dateTime(match.kickoffAt), info.label]), W / 2, boardY + 48, {
      size: 24, weight: 500, color: C.light, align: 'center',
    })
    const logoY = boardY + 110 + 72
    drawTeam(c, home, logos, 236, logoY, 144)
    drawTeam(c, away, logos, W - 236, logoY, 144)
    const center = info.cancelled ? '—' : info.score
    let scoreSize = 112
    setFont(c, scoreSize, 700, true)
    while (scoreSize > 40 && c.measureText(center).width > 280) {
      scoreSize -= 4
      setFont(c, scoreSize, 700, true)
    }
    text(c, center, W / 2, logoY, {
      size: scoreSize, weight: 700, display: true, align: 'center', color: C.gold,
    })
    const nameY = boardY + 110 + 156 + 28
    homeLines.forEach((line, index) => {
      text(c, line, 236, nameY + 22 + index * 46, {
        size: 40, weight: 700, display: true, align: 'center', color: '#ffffff',
      })
    })
    awayLines.forEach((line, index) => {
      text(c, line, W - 236, nameY + 22 + index * 46, {
        size: 40, weight: 700, display: true, align: 'center', color: '#ffffff',
      })
    })
  })
  layout.y += boardHeight + 12

  if (goals.home.length || goals.away.length) {
    const columnWidth = (W - P * 2 - 96) / 2
    const sideLines = side => goals[side].flatMap(goal => {
      const lines = wrap(ctx, goal, columnWidth, 24, 500)
      return lines.map((line, index) => ({ line, last: index === lines.length - 1 }))
    })
    const columns = { home: sideLines('home'), away: sideLines('away') }
    const columnHeight = side => columns[side].reduce((sum, item) => sum + 32 + (item.last ? 10 : 0), 0)
    const height = 78 + Math.max(columnHeight('home'), columnHeight('away')) + 20
    const y = layout.y
    layout.add(c => {
      rect(c, P, y, W - P * 2, height, C.paper)
      text(c, 'ГОЛЫ', W / 2, y + 36, { size: 28, weight: 700, display: true, align: 'center' })
      rect(c, W / 2, y + 72, 1, height - 96, C.line)
      for (const side of ['home', 'away']) {
        let lineY = y + 86
        for (const item of columns[side]) {
          text(c, item.line, side === 'home' ? W / 2 - 32 : W / 2 + 32, lineY, {
            size: 24, align: side === 'home' ? 'right' : 'left',
          })
          lineY += 32 + (item.last ? 10 : 0)
        }
      }
    })
    layout.y += height + 12
  }

  if (match.venue?.name) {
    const lines = wrap(ctx, match.venue.name, W - P * 2 - 48, 23, 500)
    const height = lines.length * 32 + 28
    const y = layout.y
    layout.add(c => {
      text(c, lines[0], W / 2, y + 30, { size: 23, color: C.muted, align: 'center' })
      lines.slice(1).forEach((line, index) => {
        text(c, line, W / 2, y + 30 + (index + 1) * 32, { size: 23, color: C.muted, align: 'center' })
      })
    })
    layout.y += height
  }
  layout.y += 24
  return layout.finish()
}

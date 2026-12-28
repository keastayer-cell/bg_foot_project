import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { formatStandingsVkText, formatTourVkText, formatMatchVkText } from '../vkCardRenderer'
import {
  copyImageBlobToClipboard, copyTextToClipboard, downloadImageBlob, sanitizeVkFilename,
} from '../vkClipboard'

const url = 'https://football-bg.example/?season=1'

const standings = {
  competition: 'Чемпионат',
  season: 'Сезон 2026',
  url,
  standings: [
    { position: 1, teamId: 1, teamName: 'Искра', matchesPlayed: 3, wins: 2, draws: 1, losses: 0, goalDifference: 4, points: 7 },
    { position: 2, teamId: 2, teamName: 'Факел', matchesPlayed: 3, points: 0 },
  ],
}

const match = {
  id: 10,
  tourName: 'Тур 5',
  seasonName: 'Сезон 2026',
  homeTeam: { id: 1, name: 'Искра', shortName: 'ИСК' },
  awayTeam: { id: 2, name: 'Факел' },
  kickoffAt: '2026-12-28T15:30:00Z',
  scheduleStatus: 'SCHEDULED',
  venue: { name: 'Стадион' },
  protocol: {
    status: 'VERIFIED',
    homeScore: 2,
    awayScore: 0,
    events: [
      { eventType: 'GOAL', teamId: 1, playerName: 'Иван Петров (ИСК)', minute: 12 },
      { eventType: 'PENALTY_GOAL', teamId: 1, playerName: 'Олег Сидоров', minute: 45, extraMinute: 2 },
      { eventType: 'YELLOW_CARD', teamId: 2, playerName: 'Другой Игрок', minute: 20 },
    ],
  },
}

describe('VK post text', () => {
  it('formats standings and preserves missing statistics', () => {
    const text = formatStandingsVkText(standings)
    expect(text).toContain('Турнирная таблица — Чемпионат · Сезон 2026')
    expect(text).toContain('1. Искра — 7 очк. (И 3, В 2, Н 1, П 0, РМ +4)')
    expect(text).toContain('2. Факел — 0 очк. (И 3, В —, Н —, П —, РМ —)')
    expect(text.endsWith(url)).toBe(true)
  })

  it('formats tour results, live matches and upcoming fixtures', () => {
    const text = formatTourVkText({
      competition: 'Чемпионат',
      season: 'Сезон 2026',
      url,
      tour: {
        name: 'Тур 5',
        matches: [
          { homeTeamName: 'Искра', awayTeamName: 'Факел', status: 'VERIFIED', homeScore: 0, awayScore: 0 },
          { homeTeamName: 'Сокол', awayTeamName: 'Заря', status: 'LIVE', homeScore: 1, awayScore: 2 },
          { homeTeamName: 'Меч', awayTeamName: 'Старт', status: 'SCHEDULED', homeScore: 0, awayScore: 0, kickoffAt: '2026-12-28T15:30:00Z' },
          { homeTeamName: 'Луч', awayTeamName: 'Волна', status: 'SCHEDULED', scheduleStatus: 'CANCELLED' },
        ],
      },
    })
    expect(text).toContain('Тур 5 — Чемпионат · Сезон 2026')
    expect(text).toContain('Искра — Факел 0 : 0')
    expect(text).toContain('Сокол — Заря 1 : 2 (матч идет)')
    expect(text).toContain('Меч — Старт — 28.12.2026, 18:30 МСК')
    expect(text).toContain('Луч — Волна — Дата не указана (матч отменён)')
    expect(text.endsWith(url)).toBe(true)
  })

  it('formats a match with goalscorers', () => {
    const text = formatMatchVkText({ match, url })
    expect(text).toContain('Сезон 2026 · Тур 5')
    expect(text).toContain('Искра 2 : 0 Факел')
    expect(text).toContain('28.12.2026, 18:30 МСК · Протокол подтвержден')
    expect(text).toContain('Стадион')
    expect(text).toContain('Искра: Иван Петров 12\', Олег Сидоров 45+2\' (пен.)')
    expect(text).not.toContain('Другой Игрок')
    expect(text.endsWith(url)).toBe(true)
  })

  it('does not show a score for an upcoming match and uses the current URL', () => {
    vi.stubGlobal('window', { location: { href: url } })
    try {
      const text = formatMatchVkText({
        match: { ...match, protocol: { status: 'SCHEDULED', homeScore: 0, awayScore: 0, events: [] } },
      })
      expect(text).toContain('Искра — Факел')
      expect(text).not.toContain('0 : 0')
      expect(text).not.toContain('Голы:')
      expect(text.endsWith(url)).toBe(true)
    } finally {
      vi.unstubAllGlobals()
    }
  })
})

describe('VK filenames', () => {
  it('sanitizes names and adds the brand and PNG extension', () => {
    expect(sanitizeVkFilename('../Тур 5: Искра / Факел.png')).toBe('football-bg-tur-5-iskra-fakel.png')
    expect(sanitizeVkFilename('football-bg-table')).toBe('football-bg-table.png')
    expect(sanitizeVkFilename('')).toBe('football-bg-card.png')
    expect(sanitizeVkFilename('///')).toBe('football-bg-card.png')
    expect(sanitizeVkFilename(null)).toBe('football-bg-card.png')
    const long = sanitizeVkFilename('a'.repeat(200))
    expect(long.length).toBeLessThanOrEqual(116)
    expect(long.endsWith('.png')).toBe(true)
  })
})

describe('VK clipboard and downloads', () => {
  let link
  let documentMock
  let blob

  beforeEach(() => {
    vi.useFakeTimers()
    blob = new Blob(['png'], { type: 'image/png' })
    link = { style: {}, click: vi.fn(), remove: vi.fn() }
    documentMock = {
      createElement: vi.fn(() => link),
      body: { appendChild: vi.fn() },
      activeElement: null,
      execCommand: vi.fn(() => true),
    }
    vi.stubGlobal('document', documentMock)
    vi.stubGlobal('navigator', {})
    vi.stubGlobal('ClipboardItem', undefined)
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:test')
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {})
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    vi.restoreAllMocks()
  })

  function enableClipboard(write) {
    class FakeClipboardItem {
      constructor(data) { this.data = data }
    }
    vi.stubGlobal('ClipboardItem', FakeClipboardItem)
    vi.stubGlobal('navigator', { clipboard: { write } })
  }

  it('passes the pending image promise to the clipboard synchronously', async () => {
    let resolve
    const pending = new Promise(done => { resolve = done })
    const write = vi.fn(async items => { await items[0].data['image/png'] })
    enableClipboard(write)

    const result = copyImageBlobToClipboard(pending)
    expect(write).toHaveBeenCalledTimes(1)
    expect(write.mock.calls[0][0][0].data['image/png']).toBe(pending)
    resolve(blob)

    await expect(result).resolves.toEqual({ mode: 'clipboard' })
    expect(link.click).not.toHaveBeenCalled()
  })

  it('downloads the image when clipboard images are unavailable', async () => {
    await expect(copyImageBlobToClipboard(Promise.resolve(blob), 'Таблица')).resolves.toEqual({ mode: 'download' })
    expect(link.download).toBe('football-bg-tablitsa.png')
    expect(link.click).toHaveBeenCalledTimes(1)
    expect(link.remove).toHaveBeenCalledTimes(1)
    vi.runAllTimers()
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:test')
  })

  it('downloads the image when clipboard writing is rejected', async () => {
    enableClipboard(vi.fn().mockRejectedValue(new Error('NotAllowedError')))
    await expect(copyImageBlobToClipboard(Promise.resolve(blob))).resolves.toEqual({ mode: 'download' })
    expect(link.click).toHaveBeenCalledTimes(1)
  })

  it('reports rendering errors without downloading', async () => {
    enableClipboard(vi.fn(async items => { await items[0].data['image/png'] }))
    await expect(copyImageBlobToClipboard(Promise.reject(new Error('render failed')))).rejects.toThrow('render failed')
    expect(link.click).not.toHaveBeenCalled()
  })

  it('downloads a PNG directly', () => {
    downloadImageBlob(blob, 'match.png')
    expect(link.href).toBe('blob:test')
    expect(link.download).toBe('football-bg-match.png')
    expect(link.click).toHaveBeenCalledOnce()
  })

  it('copies text using the clipboard API', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    vi.stubGlobal('navigator', { clipboard: { writeText } })
    await expect(copyTextToClipboard('Текст')).resolves.toEqual({ mode: 'clipboard' })
    expect(writeText).toHaveBeenCalledWith('Текст')
    expect(documentMock.execCommand).not.toHaveBeenCalled()
  })

  it('falls back to a textarea for text and restores focus', async () => {
    const textarea = {
      style: {}, setAttribute: vi.fn(), focus: vi.fn(), select: vi.fn(),
      setSelectionRange: vi.fn(), remove: vi.fn(),
    }
    const previous = { focus: vi.fn() }
    documentMock.createElement.mockReturnValue(textarea)
    documentMock.activeElement = previous
    vi.stubGlobal('navigator', { clipboard: { writeText: vi.fn().mockRejectedValue(new Error('blocked')) } })

    await expect(copyTextToClipboard('Текст поста')).resolves.toEqual({ mode: 'clipboard' })
    expect(textarea.value).toBe('Текст поста')
    expect(documentMock.execCommand).toHaveBeenCalledWith('copy')
    expect(textarea.remove).toHaveBeenCalledOnce()
    expect(previous.focus).toHaveBeenCalledOnce()

    documentMock.execCommand.mockReturnValue(false)
    await expect(copyTextToClipboard('Текст поста')).rejects.toThrow('Не удалось скопировать текст')
  })
})

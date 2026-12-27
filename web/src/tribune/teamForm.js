const win = { code: 'В', name: 'Победа' }
const draw = { code: 'Н', name: 'Ничья' }
const loss = { code: 'П', name: 'Поражение' }

const dateFormat = new Intl.DateTimeFormat('ru-RU', {
  timeZone: 'Europe/Moscow',
  day: 'numeric',
  month: 'long',
})

export function buildTeamForm(tours, standings) {
  const form = new Map(standings.map(row => [String(row.teamId), []]))
  const matches = tours
    .filter(tour => tour.published && tour.stageType === 'REGULAR')
    .flatMap(tour => tour.matches)
    .filter(match => match.status === 'VERIFIED'
      && match.scheduleStatus !== 'CANCELLED'
      && Number.isInteger(match.homeScore)
      && Number.isInteger(match.awayScore)
      && Number.isFinite(Date.parse(match.kickoffAt)))
    .sort((a, b) => Date.parse(a.kickoffAt) - Date.parse(b.kickoffAt) || a.id - b.id)

  function addResult(results, difference, match, label) {
    const outcome = difference > 0 ? win : difference < 0 ? loss : draw
    results.push({ id: match.id, code: outcome.code, title: `${outcome.name} · ${label}` })
    if (results.length > 5) results.shift()
  }

  for (const match of matches) {
    const home = form.get(String(match.homeTeamId))
    const away = form.get(String(match.awayTeamId))
    if (!home || !away) continue
    const difference = match.homeScore - match.awayScore
    const date = dateFormat.format(new Date(match.kickoffAt))
    const label = `${date} · ${match.homeTeamName} ${match.homeScore} : ${match.awayScore} ${match.awayTeamName}`
    addResult(home, difference, match, label)
    addResult(away, -difference, match, label)
  }

  return form
}

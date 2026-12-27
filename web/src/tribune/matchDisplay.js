export function winnerClass(match) {
  if (!['VERIFIED', 'FINISHED'].includes(match.status)) return ''
  const { homeScore, awayScore } = match
  if (!Number.isInteger(homeScore) || !Number.isInteger(awayScore) || homeScore === awayScore) return ''
  return homeScore > awayScore ? 'home-won' : 'away-won'
}

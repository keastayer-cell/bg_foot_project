const users = {
  TEAM_REP: {
    userId: 2,
    id: 2,
    email: 'rep@example.com',
    name: 'Анна Представитель',
    roles: ['TEAM_REP'],
    mustChangePassword: false,
  },
  REFEREE: {
    userId: 3,
    id: 3,
    email: 'referee@example.com',
    name: 'Иван Рефери',
    roles: ['REFEREE'],
    mustChangePassword: false,
  },
  SUPER_ADMIN: {
    userId: 1,
    id: 1,
    email: 'admin@example.com',
    name: 'Антон Администратор',
    roles: ['SUPER_ADMIN'],
    mustChangePassword: false,
  },
}

const activeSeason = {
  id: 1,
  name: 'Сезон 2026',
  status: 'ACTIVE',
  roundsCount: 2,
  regularToursCount: 10,
  playoffEnabled: false,
  maxRosterSize: 20,
  applicationOpen: true,
  applicationSubmittable: true,
  applicationStatus: 'DRAFT',
  selectedPlayersCount: 1,
}

const scheduledMatch = {
  id: 101,
  seasonName: activeSeason.name,
  tourName: 'Тур 1',
  kickoffAt: '2026-08-01T15:00:00Z',
  homeTeam: { id: 20, name: 'Альфа' },
  awayTeam: { id: 21, name: 'Бета' },
  homeLineup: {
    teamId: 20,
    teamName: 'Альфа',
    submittedAt: '2026-07-31T12:00:00Z',
    players: [
      { playerId: 201, playerName: 'Алексей Первый', sortOrder: 1, isGoalkeeper: false },
    ],
    availablePlayers: [],
  },
  awayLineup: {
    teamId: 21,
    teamName: 'Бета',
    submittedAt: '2026-07-31T12:10:00Z',
    players: [
      { playerId: 202, playerName: 'Борис Второй', sortOrder: 1, isGoalkeeper: false },
    ],
    availablePlayers: [],
  },
  availableReferees: [
    { id: 3, fullName: 'Иван Рефери', city: 'Богородск' },
  ],
  protocol: {
    status: 'SCHEDULED',
    homeScore: null,
    awayScore: null,
    events: [],
  },
}

const seasonOverview = {
  teams: [
    { id: 20, name: 'Альфа' },
    { id: 21, name: 'Бета' },
  ],
  standings: [
    {
      position: 1,
      teamId: 20,
      teamName: 'Альфа',
      matchesPlayed: 1,
      goalsFor: 2,
      goalsAgainst: 0,
      goalDifference: 2,
      points: 3,
    },
    {
      position: 2,
      teamId: 21,
      teamName: 'Бета',
      matchesPlayed: 1,
      goalsFor: 0,
      goalsAgainst: 2,
      goalDifference: -2,
      points: 0,
    },
  ],
  tours: [
    {
      id: 11,
      name: 'Тур 1',
      roundNumber: 1,
      stageType: 'REGULAR',
      matches: [
        {
          id: 101,
          homeTeamName: 'Альфа',
          awayTeamName: 'Бета',
          kickoffAt: scheduledMatch.kickoffAt,
          status: 'SCHEDULED',
          homeScore: null,
          awayScore: null,
        },
      ],
    },
  ],
  standingsConfig: {
    lastCalculatedAt: '2026-07-31T20:00:00Z',
  },
}

const teamPlayer = {
  id: 201,
  fullName: 'Алексей Первый',
  birthDate: '2000-01-01',
  isGoalkeeper: false,
  selectedForSeason: true,
  seasons: [{ id: 1, name: activeSeason.name }],
}

function json(route, payload, status = 200) {
  return route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(payload),
  })
}

async function mockProductBackend(page, role = null) {
  const user = role ? users[role] : null

  // Keep the mocked session available to pages opened by target="_blank".
  await page.context().route('http://127.0.0.1:8080/api/**', async (route) => {
    const request = route.request()
    const url = new URL(request.url())
    const path = url.pathname

    if (path === '/api/auth/refresh' && user) {
      return json(route, { token: 'journey-token', ...user })
    }
    if (path === '/api/auth/me' && user) {
      return json(route, user)
    }
    if ((path === '/api/admin/access/me' || path === '/api/account') && user) {
      return json(route, {
        ...user,
        teamScopes: role === 'TEAM_REP'
          ? [{ teamId: 20, teamName: 'Альфа', canEditRoster: true, canEditApplication: true }]
          : [],
      })
    }

    if (path === '/api/account/favorites' || path === '/api/account/notification-settings') {
      return json(route, [])
    }
    if (path === '/api/seasons/1/competitions') {
      return json(route, [{ id: 1, seasonId: 1, name: 'Чемпионат', type: 'CHAMPIONSHIP' }])
    }
    if (path === '/api/seasons') {
      return json(route, [activeSeason])
    }
    if (path === '/api/seasons/1/overview') {
      return json(route, seasonOverview)
    }
    if (path === '/api/seasons/1/player-stats') {
      return json(route, [])
    }
    if (path === '/api/league/overview') {
      return json(route, {
        officials: [
          {
            id: 1,
            fullName: 'Сергей Руководитель',
            positionTitle: 'Руководитель лиги',
            bio: 'Организация соревнований',
          },
        ],
        venues: [],
        seasonDocuments: [],
      })
    }

    if (path === '/api/matches/101' && request.method() === 'GET') {
      return json(route, scheduledMatch)
    }
    if (path === '/api/matches/101/protocol' && request.method() === 'PUT') {
      const payload = request.postDataJSON()
      return json(route, {
        ...scheduledMatch,
        protocol: {
          ...scheduledMatch.protocol,
          ...payload,
        },
      })
    }

    if (path === '/api/team-rep/seasons') {
      return json(route, [activeSeason])
    }
    if (path === '/api/team-rep/players') {
      return json(route, [teamPlayer])
    }
    if (path === '/api/team-rep/transfers/incoming-pending') {
      return json(route, {
        totalPendingCount: 0,
        requests: [],
        pageNumber: 0,
        pageSize: 20,
        totalElements: 0,
        totalPages: 0,
      })
    }
    if (path === '/api/team-rep/seasons/1/players') {
      return json(route, {
        seasonId: 1,
        ...activeSeason,
        players: [teamPlayer],
        availablePlayers: [],
      })
    }
    if (path === '/api/team-rep/seasons/1/transfers') {
      const requests = [
        {
          id: 401,
          playerId: 31,
          playerName: 'Иван Соколов',
          playerGoalkeeper: false,
          fromTeamId: 21,
          fromTeamName: 'Бета',
          toTeamId: 20,
          toTeamName: 'Альфа',
          status: 'PENDING',
          requestComment: 'Усиление состава перед решающими турами.',
          requestedAt: '2026-09-07T10:00:00+03:00',
          requestedByName: 'Представитель Альфы',
          canApprove: false,
          canReject: false,
          canRevoke: true,
        },
        {
          id: 402,
          playerId: 32,
          playerName: 'Павел Орлов',
          playerGoalkeeper: false,
          fromTeamId: 21,
          fromTeamName: 'Бета',
          toTeamId: 20,
          toTeamName: 'Альфа',
          status: 'APPROVED',
          requestedAt: '2026-09-04T10:00:00+03:00',
          requestedByName: 'Представитель Альфы',
          canApprove: false,
          canReject: false,
          canRevoke: false,
        },
        {
          id: 403,
          playerId: 33,
          playerName: 'Максим Волков',
          playerGoalkeeper: true,
          fromTeamId: 21,
          fromTeamName: 'Бета',
          toTeamId: 20,
          toTeamName: 'Альфа',
          status: 'REJECTED',
          requestedAt: '2026-09-02T10:00:00+03:00',
          requestedByName: 'Представитель Альфы',
          canApprove: false,
          canReject: false,
          canRevoke: false,
        },
        {
          id: 404,
          playerId: 34,
          playerName: 'Артём Белов',
          playerGoalkeeper: false,
          fromTeamId: 21,
          fromTeamName: 'Бета',
          toTeamId: 20,
          toTeamName: 'Альфа',
          status: 'REVOKED',
          requestedAt: '2026-08-30T10:00:00+03:00',
          requestedByName: 'Представитель Альфы',
          canApprove: false,
          canReject: false,
          canRevoke: false,
        },
      ]
      return json(route, {
        seasonId: 1,
        seasonName: activeSeason.name,
        seasonStatus: 'ACTIVE',
        teamId: 20,
        teamName: 'Альфа',
        privilegedAccess: role === 'REFEREE' || role === 'SUPER_ADMIN',
        transferWindowOpen: true,
        selectedPlayersCount: 1,
        maxRosterSize: 20,
        sourceTeams: [{ id: 21, name: 'Бета' }],
        targetTeams: [{ id: 20, name: 'Альфа' }, { id: 21, name: 'Бета' }],
        requests,
        pageNumber: 0,
        pageSize: 20,
        totalElements: requests.length,
        totalPages: 1,
      })
    }

    if (path === '/api/admin/access/users') {
      return json(route, {
        content: [
          {
            id: 22,
            email: 'user@example.com',
            name: 'Пользователь Лиги',
            roles: ['USER'],
            mustChangePassword: false,
          },
        ],
        number: 0,
        totalPages: 1,
        totalElements: 1,
      })
    }
    if (path === '/api/admin/access/users/22') {
      return json(route, {
        userId: 22,
        email: 'user@example.com',
        name: 'Пользователь Лиги',
        roles: ['USER'],
        teamScopes: [],
        mustChangePassword: false,
      })
    }
    if (path === '/api/health') {
      return json(route, { status: 'UP' })
    }

    return json(route, [])
  })
}

async function restoreSession(page, role) {
  await mockProductBackend(page, role)
  await page.addInitScript(() => {
    localStorage.setItem('football_stats_persistent_session', '1')
  })
}

export { users, activeSeason, scheduledMatch, seasonOverview, teamPlayer, mockProductBackend, restoreSession }

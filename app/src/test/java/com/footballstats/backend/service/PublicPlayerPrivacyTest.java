package com.footballstats.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.footballstats.backend.domain.Player;
import com.footballstats.backend.repository.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicPlayerPrivacyTest {
    @Mock PlayerRepository players;
    @Mock PlayerTeamRepository memberships;
    @Mock TeamRepository teams;
    @Mock MediaAssetService media;
    @Mock SeasonPlayerService seasons;
    @Mock SeasonApplicationRepository applications;
    @Mock TourMatchRepository matches;
    @Mock SeasonTeamRepository seasonTeams;
    @InjectMocks TeamProfileService profiles;
    @InjectMocks PlayerManagementService service;

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @ParameterizedTest
    @ValueSource(strings = {"GUEST", "USER", "TEAM_REP", "REFEREE", "SUPER_ADMIN"})
    void serializesSensitiveFieldsOnlyForStaff(String role) {
        if (!role.equals("GUEST")) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                role, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
        }
        Player player = new Player();
        player.setFullName("Игрок");
        player.setResidence("Город");
        player.setBirthDate(LocalDate.of(1998, 7, 1));
        org.springframework.test.util.ReflectionTestUtils.setField(player, "id", 1L);
        when(players.findById(1L)).thenReturn(Optional.of(player));
        var json = new ObjectMapper().findAndRegisterModules().valueToTree(service.getPlayer(1L));
        boolean staff = role.equals("REFEREE") || role.equals("SUPER_ADMIN");
        assertThat(json.has("birthDate")).isEqualTo(staff);
        assertThat(json.has("residence")).isEqualTo(staff);
        assertThat(json.get("fullName").asText()).isEqualTo("Игрок");

        var entry = new com.footballstats.backend.domain.SeasonPlayer();
        entry.setPlayer(player);
        when(teams.findById(2L)).thenReturn(Optional.of(new com.footballstats.backend.domain.Team()));
        when(seasons.listActiveSeasonPlayers(2L, 3L)).thenReturn(List.of(entry));
        var roster = new ObjectMapper().findAndRegisterModules().valueToTree(profiles.getSeasonRoster(2L, 3L));
        var row = roster.get("players").get(0);
        assertThat(row.has("birthDate")).isEqualTo(staff);
        assertThat(row.has("residence")).isEqualTo(staff);
    }
}

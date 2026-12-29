package com.footballstats.backend.service;

import com.footballstats.backend.service.MatchProtocolService.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class MatchProtocolPdfTest {
    private final SeasonProtocolArchiveService service = new SeasonProtocolArchiveService();

    private SeasonProtocolExportMatchData match(int players, String note) {
        var roster = IntStream.rangeClosed(1, players)
            .mapToObj(i -> new SeasonProtocolExportPlayerData((long)i,
                i == 1 ? "Александр Александров Александрович Длинная-Фамилия" : "Игрок " + i,
                i, i <= 11, 0, 0, 0)).toList();
        return new SeasonProtocolExportMatchData(7L, "Финал", OffsetDateTime.parse("2026-12-31T22:30:00Z"),
            "Футбольный клуб Богородского округа", "Волга", 0, 0, false, false, note,
            List.of(new SeasonProtocolExportRefereeData("Главный арбитр", "Пётр Иванов")),
            List.of(new SeasonProtocolExportTeamData("Футбольный клуб Богородского округа", roster),
                    new SeasonProtocolExportTeamData("Волга", List.of())), "final.pdf",
            new PdfDetails("data:image/png;base64,broken!", null, Map.of()), new ProtocolSection("cup-3", "Кубок · Лиги"));
    }

    @Test void singleAndArchivedPdfHaveSearchableTextAndMoscowTime() throws Exception {
        var data = match(14, "Проверено");
        var single = service.buildMatchProtocolPdf("Кубок", data).bytes();
        var archive = service.buildSeasonProtocolsArchive("Кубок", List.of(data)).bytes();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("Кубок_·_Лиги_3/Финал/7_final.pdf");
            for (var bytes : List.of(single, zip.readAllBytes())) {
                try (var doc = PDDocument.load(bytes)) {
                    assertThat(doc.getNumberOfPages()).isEqualTo(1);
                    assertThat(new PDFTextStripper().getText(doc)).contains("ФУТБОЛ БОГОРОДСК", "01.01.2027",
                        "01:30 МСК", "0:0", "Длинная-Фамилия", "Игрок 14", "Пётр Иванов", "Проверено", "подпись");
                }
            }
        }
    }

    @Test void seasonZipSeparatesRoundsAndSameNamedCupsWithoutFilenameCollisions() throws Exception {
        var game = match(1, "Протокол");
        var sections = List.of(new ProtocolSection("regular", "Чемпионат"),
            new ProtocolSection("playoff", "Плей-офф"), new ProtocolSection("cup-1", "Кубок · Весна"),
            new ProtocolSection("cup-2", "Кубок · Весна"), new ProtocolSection("cup-2", "Кубок · Весна"));
        var games = IntStream.range(0, sections.size()).mapToObj(i -> new SeasonProtocolExportMatchData(
            (long)i + 1, i == 0 ? "1 тур" : "Финал", game.kickoffAt(), "А", "Б", 0, 0, false, false, "",
            game.referees(), game.teams(), "match.pdf", game.pdf(), sections.get(i))).toList();
        var archive = service.buildSeasonProtocolsArchive("Лига", games);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(archive.bytes()))) {
            for (var expected : List.of("Чемпионат/01_тур/1_match.pdf", "Чемпионат/Плей-офф/Финал/2_match.pdf",
                    "Кубок_·_Весна_1/Финал/3_match.pdf", "Кубок_·_Весна_2/Финал/4_match.pdf", "Кубок_·_Весна_2/Финал/5_match.pdf")) {
                assertThat(zip.getNextEntry().getName()).isEqualTo(expected);
                try (var doc = PDDocument.load(zip.readAllBytes())) {
                    assertThat(doc.getNumberOfPages()).isEqualTo(1);
                }
            }
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    @Test void printsLastSubstituteAndEndOfLongNote() throws Exception {
        var data = match(45, "Замечание ".repeat(900) + "Конец записи");
        try (var doc = PDDocument.load(service.buildMatchProtocolPdf("Лига", data).bytes())) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(2);
            assertThat(new PDFTextStripper().getText(doc).replaceAll("\\s+", " ")).contains("Игрок 45", "Конец записи", "подпись");
        }
    }
}

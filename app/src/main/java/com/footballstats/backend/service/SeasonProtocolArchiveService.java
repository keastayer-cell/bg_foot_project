package com.footballstats.backend.service;

import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class SeasonProtocolArchiveService {

    public ArchivePayload buildSeasonProtocolsArchive(
        String seasonName,
        List<MatchProtocolService.SeasonProtocolExportMatchData> matches
    ) {
        return buildSeasonProtocolsArchive(seasonName, matches, false);
    }

    public ArchivePayload buildSeasonProtocolsArchive(
        String seasonName, List<MatchProtocolService.SeasonProtocolExportMatchData> matches, boolean singleSection
    ) {
        if (matches == null || matches.isEmpty()) {
            throw new IllegalArgumentException("В выбранном сезоне нет подтвержденных протоколов для выгрузки.");
        }

        String normalizedSeasonName = seasonName == null || seasonName.isBlank() ? "season" : seasonName.trim();
        String suffix = singleSection ? "_" + folder(matches.getFirst().section()) : "";
        String archiveFileName = sanitizeFileName("Протоколы_" + normalizedSeasonName + suffix, "protocols") + ".zip";

        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             ZipOutputStream zipOutputStream = new ZipOutputStream(outputStream)) {
            for (MatchProtocolService.SeasonProtocolExportMatchData match : matches) {
                byte[] pdfBytes = MatchProtocolPdf.render(normalizedSeasonName, match);
                String tour = sanitizeFileName(match.tourName(), "Матчи").replaceFirst("^([1-9])_тур$", "0$1_тур");
                String path = folder(match.section()) + "/" + tour + "/" + match.matchId() + "_"
                    + sanitizeFileName(match.fileName(), "match-protocol.pdf");
                ZipEntry entry = new ZipEntry(path);
                zipOutputStream.putNextEntry(entry);
                zipOutputStream.write(pdfBytes);
                zipOutputStream.closeEntry();
            }
            zipOutputStream.finish();
            return new ArchivePayload(archiveFileName, outputStream.toByteArray());
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось сформировать архив протоколов сезона.", exception);
        }
    }

    public PdfPayload buildMatchProtocolPdf(
        String seasonName,
        MatchProtocolService.SeasonProtocolExportMatchData match
    ) {
        if (match == null) {
            throw new IllegalArgumentException("Протокол матча не найден.");
        }

        String normalizedSeasonName = seasonName == null || seasonName.isBlank() ? "season" : seasonName.trim();
        try {
            return new PdfPayload(sanitizeFileName(match.fileName(), "match-protocol.pdf"), MatchProtocolPdf.render(normalizedSeasonName, match));
        } catch (IOException exception) {
            throw new IllegalStateException("Не удалось сформировать PDF протокола матча.", exception);
        }
    }

    private String folder(MatchProtocolService.ProtocolSection section) {
        if ("playoff".equals(section.key())) return "Чемпионат/Плей-офф";
        String suffix = section.key().startsWith("cup-") ? "_" + section.key().substring(4) : "";
        return sanitizeFileName(section.label(), "Турнир") + suffix;
    }

    private String sanitizeFileName(String fileName, String fallback) {
        String normalized = fileName == null || fileName.isBlank() ? fallback : fileName.trim();
        return normalized.replaceAll("^[.]+|[.]+$|\\p{Cntrl}", "_")
            .replaceAll("[\\\\/:*?\"<>|]", "_")
            .replaceAll("\\s+", "_");
    }

    public record ArchivePayload(String fileName, byte[] bytes) {}

    public record PdfPayload(String fileName, byte[] bytes) {}
}

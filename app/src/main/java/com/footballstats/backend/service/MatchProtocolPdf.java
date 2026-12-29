package com.footballstats.backend.service;

import com.footballstats.backend.domain.MatchEventType;
import com.footballstats.backend.service.MatchProtocolService.PdfEvent;
import com.footballstats.backend.service.MatchProtocolService.SeasonProtocolExportMatchData;
import com.footballstats.backend.service.MatchProtocolService.SeasonProtocolExportPlayerData;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static com.footballstats.backend.domain.MatchEventType.*;

/** Coordinates in points from the top left of A4. Each document owns its font subsets. */
final class MatchProtocolPdf {
    private static final Color INK = new Color(0x171A22), MUTED = new Color(0x505868),
        GOLD = new Color(0xFFCE26), PAPER = new Color(0xEFF1F5), LINE = new Color(0xD4D9E1);
    private static final float H = PDRectangle.A4.getHeight(), L = 28, R = 567, MID = 297.5f,
        COL = 261, RIGHT = R - COL, END = 790;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy   HH:mm 'МСК'")
        .withZone(ZoneId.of("Europe/Moscow"));

    private final PDDocument doc;
    private final PDType0Font regular, bold, display;
    private final SeasonProtocolExportMatchData match;
    private final PDImageXObject emblem;
    private PDPageContentStream out;
    private float y;

    static byte[] render(String season, SeasonProtocolExportMatchData match) throws IOException {
        try (var doc = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            doc.getDocumentInformation().setTitle("Протокол матча • " + match.homeTeamName() + " — " + match.awayTeamName());
            var pdf = new MatchProtocolPdf(doc, match);
            try {
                pdf.page();
                pdf.scoreboard(season);
                pdf.lineups();
                pdf.officials();
            } finally {
                if (pdf.out != null) pdf.out.close();
            }
            doc.save(bytes);
            return bytes.toByteArray();
        }
    }

    private MatchProtocolPdf(PDDocument doc, SeasonProtocolExportMatchData match) throws IOException {
        this.doc = doc;
        this.match = match;
        regular = font("GolosText400.ttf");
        bold = font("GolosText700.ttf");
        display = font("Oswald600.ttf");
        try (var in = asset("league-emblem.png")) {
            emblem = PDImageXObject.createFromByteArray(doc, in.readAllBytes(), "league");
        }
    }

    private static InputStream asset(String name) throws IOException {
        var in = MatchProtocolPdf.class.getResourceAsStream("/protocol/" + name);
        if (in == null) throw new IOException("Нет ресурса протокола " + name);
        return in;
    }

    private PDType0Font font(String name) throws IOException {
        try (var in = asset(name)) {
            return PDType0Font.load(doc, in);
        }
    }

    private void page() throws IOException {
        if (out != null) out.close();
        var page = new PDPage(PDRectangle.A4);
        doc.addPage(page);
        out = new PDPageContentStream(doc, page);
        rect(L, 24, R-L, 3, GOLD);
        image(emblem, L + 15, 49, 31);
        text(display, 14, INK, L+37, 54, "ФУТБОЛ БОГОРОДСК");
        right(bold, 10, INK, R, 52, "ПРОТОКОЛ МАТЧА   /   № " + match.matchId());
        rect(L, 803, R-L, .7f, LINE);
        text(regular, 8, MUTED, L, 818, "Футбол Богородск    /    Протокол матча № " + match.matchId());
        right(bold, 8, INK, R, 818, "Стр. " + doc.getNumberOfPages());
        y = 73;
        if (doc.getNumberOfPages() > 1) {
            paragraph(match.homeTeamName() + "   " + score() + "   " + match.awayTeamName(), bold, 11, INK);
            y += 8;
        }
    }

    private String score() {
        return (match.homeScore() == null ? "–" : match.homeScore()) + ":" +
            (match.awayScore() == null ? "–" : match.awayScore());
    }

    private void scoreboard(String season) throws IOException {
        String date = match.kickoffAt() == null ? "" : DATE.format(match.kickoffAt());
        right(bold, 9, MUTED, R, y+9, date);
        for (String line : lines(season + "   /   " + value(match.tourName()), regular, 9, 405)) {
            text(regular, 9, MUTED, L, y+9, line);
            y += 12;
        }
        y += 12;
        var home = lines(match.homeTeamName(), bold, 12, 155);
        var away = lines(match.awayTeamName(), bold, 12, 155);
        float height = Math.max(72, 24 + 15 * Math.max(home.size(), away.size()));
        float mid = y + height/2;
        rect(L, y, R-L, height, PAPER);
        crest(match.pdf().homeLogo(), match.homeTeamName(), L+29, mid);
        crest(match.pdf().awayLogo(), match.awayTeamName(), R-29, mid);
        float row = mid + 4 - (home.size()-1)*7.5f;
        for (String line : home) {
            right(bold, 12, INK, MID-59, row, line);
            row += 15;
        }
        row = mid + 4 - (away.size()-1)*7.5f;
        for (String line : away) {
            text(bold, 12, INK, MID+59, row, line);
            row += 15;
        }
        float size = Math.min(36, 90 / width(display, 1, score()));
        center(display, size, INK, MID, mid + size*.38f, score());
        rect(MID-19, mid+21, 38, 3, GOLD);
        y += height + 14;
        if (match.homeTechnicalDefeat() || match.awayTechnicalDefeat()) {
            paragraph("Техническое поражение: " + (match.homeTechnicalDefeat() ? match.homeTeamName() : "")
                + (match.homeTechnicalDefeat() && match.awayTechnicalDefeat() ? ", " : "")
                + (match.awayTechnicalDefeat() ? match.awayTeamName() : ""), bold, 10, INK);
            y += 6;
        }
    }

    private void image(PDImageXObject img, float x, float mid, float size) throws IOException {
        float scale = size / Math.max(img.getWidth(), img.getHeight());
        float w = img.getWidth()*scale, h = img.getHeight()*scale;
        out.drawImage(img, x-w/2, H-mid-h/2, w, h);
    }

    private void crest(String url, String name, float x, float mid) throws IOException {
        if (url != null && (url.startsWith("data:image/png;base64,") || url.startsWith("data:image/jpeg;base64,"))) {
            PDImageXObject logo = null;
            try {
                logo = PDImageXObject.createFromByteArray(doc, Base64.getDecoder().decode(url.substring(url.indexOf(',')+1)), "team");
            } catch (IllegalArgumentException | IOException invalidLogo) {
                // Legacy records can contain invalid images. Use the same initials as for a missing badge.
            }
            if (logo != null) {
                image(logo, x, mid, 38);
                return;
            }
        }
        out.setNonStrokingColor(INK);
        out.moveTo(x-15, H-mid+16);
        out.lineTo(x+15, H-mid+16);
        out.lineTo(x+15, H-mid-8);
        out.lineTo(x, H-mid-18);
        out.lineTo(x-15, H-mid-8);
        out.closePath();
        out.fill();
        rect(x-10, mid-12, 20, 2, GOLD);
        StringBuilder initials = new StringBuilder();
        for (String word : value(name).split(" ")) {
            if (!word.isBlank()) initials.appendCodePoint(word.codePointAt(0));
            if (initials.length() >= 2) break;
        }
        center(display, 12, Color.WHITE, x, mid+5, initials.toString().toUpperCase(Locale.ROOT));
    }

    private record Row(String label, SeasonProtocolExportPlayerData player, List<String> names, String events) {
        float height() {
            return player == null ? 17 : 19 + (names.size()-1)*12 + (events.isEmpty() ? 0 : 11);
        }
    }

    private List<Row> rows(int side) throws IOException {
        var result = new ArrayList<Row>();
        if (match.teams().size() <= side) {
            return List.of(new Row("Состав не указан", null, List.of(), ""));
        }
        var players = match.teams().get(side).players().stream()
            .sorted(Comparator.comparingInt(SeasonProtocolExportPlayerData::sortOrder)).toList();
        for (boolean starter : new boolean[]{true, false}) {
            boolean first = true;
            for (var p : players) {
                if (p.isStarter() != starter) continue;
                if (first) result.add(new Row(starter ? "Основной состав" : "Запасные", null, List.of(), ""));
                first = false;
                var notes = new ArrayList<String>();
                event(notes, side, p, PENALTY_GOAL, "С пенальти");
                event(notes, side, p, MISSED_PENALTY, "Не забил пен.");
                event(notes, side, p, OWN_GOAL, "Автогол");
                result.add(new Row("", p, lines(p.playerName(), regular, 9, 171), String.join("    ", notes)));
            }
        }
        if (result.isEmpty()) result.add(new Row("Состав не указан", null, List.of(), ""));
        return result;
    }

    private void event(List<String> notes, int side, SeasonProtocolExportPlayerData p, MatchEventType type, String label) {
        Long count = match.pdf().counts().get(new PdfEvent(side == 0, p.playerId(), type));
        if (count != null) notes.add(label + ": " + count);
    }

    private void lineups() throws IOException {
        var home = rows(0);
        var away = rows(1);
        int a = 0, b = 0;
        while (a < home.size() || b < away.size()) {
            if (y > END-110) page();
            var leftNames = lines(match.homeTeamName(), bold, 10, COL-16);
            var rightNames = lines(match.awayTeamName(), bold, 10, COL-16);
            float headerHeight = 11 + 13*Math.max(leftNames.size(), rightNames.size());
            header(L, leftNames, headerHeight);
            header(RIGHT, rightNames, headerHeight);
            y += headerHeight + 18;
            float top = y;
            int previous = a + b;
            a = column(home, a, L);
            float bottom = y;
            y = top;
            b = column(away, b, RIGHT);
            if (previous == a + b) throw new IOException("Строка состава не помещается на странице");
            y = Math.max(bottom, y);
            if (a < home.size() || b < away.size()) page();
        }
        y += 10;
        paragraph("Г — голы, включая пенальти     /     ЖК — жёлтые карточки     /     КК — удаления", regular, 8, MUTED);
        y += 15;
    }

    private void header(float x, List<String> names, float height) throws IOException {
        rect(x, y, COL, height, INK);
        rect(x, y, 3, height, GOLD);
        float base = y + 15;
        for (String line : names) {
            text(bold, 10, Color.WHITE, x+9, base, line);
            base += 13;
        }
        base = y+height+12;
        center(bold, 8, MUTED, x+11, base, "№");
        text(bold, 8, MUTED, x+24, base, "Игрок");
        center(bold, 8, MUTED, x+205, base, "Г");
        center(bold, 8, MUTED, x+227, base, "ЖК");
        center(bold, 8, MUTED, x+249, base, "КК");
    }

    private int column(List<Row> rows, int index, float x) throws IOException {
        for (; index < rows.size(); index++) {
            var row = rows.get(index);
            var p = row.player();
            float required = row.height();
            if (p == null && index+1 < rows.size()) required += rows.get(index+1).height();
            if (y+required > END) break;
            if (p == null) {
                rect(x, y, COL, row.height(), PAPER);
                text(bold, 8, MUTED, x+6, y+11.5f, row.label());
            } else {
                float base = y+13;
                center(regular, 8, MUTED, x+11, base, String.valueOf(p.sortOrder()));
                for (String line : row.names()) {
                    text(regular, 9, INK, x+24, base, line);
                    base += 12;
                }
                if (!row.events().isEmpty()) text(regular, 7.5f, MUTED, x+24, base-1, row.events());
                stat(x+205, p.goals(), INK);
                stat(x+227, p.yellowCards(), GOLD);
                stat(x+249, p.redCards(), new Color(0xAD2634));
                rect(x, y+row.height()-.45f, COL, .45f, LINE);
            }
            y += row.height();
        }
        return index;
    }

    private void stat(float x, int count, Color color) throws IOException {
        if (count <= 0) return;
        if (color != INK) rect(x-7, y+3, 14, 13, color);
        center(bold, 9, color == GOLD || color == INK ? INK : Color.WHITE, x, y+13, String.valueOf(count));
    }

    private void officials() throws IOException {
        // Keep the normal three-official block, a short note and the signature together.
        if (y+151 > END) page();
        section("СУДЕЙСКАЯ БРИГАДА");
        for (var ref : match.referees()) {
            var names = lines(ref.name() == null || ref.name().isBlank() ? "Не назначен" : ref.name(), bold, 9, 415);
            if (y+names.size()*14 > END) page();
            text(regular, 9, MUTED, L, y+10, ref.label());
            for (String name : names) {
                text(bold, 9, INK, L+115, y+10, name);
                y += 14;
            }
        }
        y += 10;
        if (match.note() != null && !match.note().isBlank()) {
            if (y+77 > END) page();
            section("ПРИМЕЧАНИЕ");
            for (String note : match.note().split("\\R")) paragraph(note, regular, 9, INK);
        }
        if (y+45 > END) page();
        y = Math.max(y+34, END-15);
        text(bold, 9, INK, L, y, "Главный судья");
        rect(L+90, y, 158, .7f, MUTED);
        center(regular, 8, MUTED, L+169, y+11, "подпись");
    }

    private void section(String label) throws IOException {
        rect(L, y, 3, 13, GOLD);
        text(display, 11, INK, L+8, y+11, label);
        y += 21;
    }

    private void paragraph(String line, PDType0Font font, float size, Color color) throws IOException {
        for (String part : lines(line, font, size, R-L)) {
            if (y+size+4 > END) page();
            text(font, size, color, L, y+size, part);
            y += size+4;
        }
    }

    private void rect(float x, float top, float w, float h, Color color) throws IOException {
        out.setNonStrokingColor(color);
        out.addRect(x, H-top-h, w, h);
        out.fill();
    }

    private String value(String raw) {
        return raw == null ? "" : raw.strip().replaceAll("[\\s\\p{Cc}]+", " ");
    }

    private String printable(PDType0Font font, String raw) throws IOException {
        String s = value(raw);
        try {
            font.encode(s);
            return s;
        } catch (IllegalArgumentException unsupported) {
            // Only inspect characters individually when the font cannot encode the full line.
        }
        var result = new StringBuilder();
        for (int i = 0; i < s.length();) {
            int cp = s.codePointAt(i);
            try {
                font.encode(new String(Character.toChars(cp)));
                result.appendCodePoint(cp);
            } catch (IllegalArgumentException unsupported) {
                result.append('?');
            }
            i += Character.charCount(cp);
        }
        return result.toString();
    }

    private float width(PDType0Font font, float size, String s) throws IOException {
        return font.getStringWidth(s)*size/1000;
    }

    private List<String> lines(String raw, PDType0Font font, float size, float max) throws IOException {
        List<String> result = new ArrayList<>();
        String line = "";
        for (String word : printable(font, raw).split(" ")) {
            if (!line.isEmpty() && width(font, size, line + " " + word) > max) {
                result.add(line);
                line = "";
            }
            if (!line.isEmpty()) line += " ";
            if (width(font, size, word) <= max) {
                line += word;
                continue;
            }
            for (int i = 0; i < word.length();) {
                int cp = word.codePointAt(i);
                String next = new String(Character.toChars(cp));
                if (width(font, size, line + next) > max) {
                    result.add(line);
                    line = "";
                }
                line += next;
                i += Character.charCount(cp);
            }
        }
        result.add(line);
        return result;
    }

    private void center(PDType0Font font, float size, Color color, float x, float base, String s) throws IOException {
        text(font, size, color, x-width(font, size, printable(font, s))/2, base, s);
    }

    private void right(PDType0Font font, float size, Color color, float x, float base, String s) throws IOException {
        text(font, size, color, x-width(font, size, printable(font, s)), base, s);
    }

    private void text(PDType0Font font, float size, Color color, float x, float base, String s) throws IOException {
        out.setNonStrokingColor(color);
        out.beginText();
        out.setFont(font, size);
        out.newLineAtOffset(x, H-base);
        out.showText(printable(font, s));
        out.endText();
    }
}

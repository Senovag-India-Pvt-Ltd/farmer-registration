package com.sericulture.registration.service.tradermigration;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;

/**
 * SR-016: reads the legacy trader licence register (.csv or .xlsx, first sheet) and parses each row.
 * Headers are matched case / space insensitively ("Legacy Licence Number" == "legacy_licence_number").
 */
public final class LegacyTraderFile {

    public static final List<String> COLUMNS = List.of(
            "legacy_licence_number", "trader_name", "trader_type", "licence_issue_date",
            "father_name", "mobile_number", "address", "district", "market",
            "licence_fee", "challan_number", "gst_number", "premises_description", "silk_type");
    public static final List<String> REQUIRED = List.of("legacy_licence_number", "trader_name", "trader_type", "licence_issue_date");

    /** STRICT: an impossible date such as 31-02-2020 is rejected instead of being moved to 29-02-2020. */
    private static final List<DateTimeFormatter> DATE_FORMATS = java.util.stream.Stream.of(
                    "uuuu-MM-dd", "dd-MM-uuuu", "dd/MM/uuuu", "d/M/uuuu", "d-M-uuuu", "dd.MM.uuuu")
            .map(p -> DateTimeFormatter.ofPattern(p).withResolverStyle(ResolverStyle.STRICT))
            .toList();

    public static class FileFormatException extends RuntimeException {
        public FileFormatException(String message) {
            super(message);
        }
    }

    public record Row(int number, Map<String, String> values) {
    }

    public record Sheet(List<String> headerKeys, List<Row> rows) {
    }

    /** A valid legacy licence row. */
    public record Parsed(String licenceNumber, String licenceKey, String traderName, String traderType, LocalDate issueDate,
                         String fatherName, String mobile, String address, String district, String market,
                         BigDecimal licenceFee, String challanNumber, String gstNumber, String premises, String silkType) {
    }

    public record Outcome(Parsed row, List<String> errors) {
        public boolean ok() {
            return row != null && errors.isEmpty();
        }
    }

    private LegacyTraderFile() {
    }

    public static String headerKey(String header) {
        if (header == null) return "";
        return header.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    /** Licence numbers are compared upper case and without any white space. */
    public static String licenceKey(String licence) {
        return licence == null ? null : licence.replaceAll("[\\s\\u00A0]+", "").toUpperCase(Locale.ROOT);
    }

    /** Names are compared on letters only, upper case ("K. Ramesh" == "K RAMESH"). */
    public static String nameKey(String s) {
        return s == null ? "" : s.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}]", "");
    }

    // ------------------------------------------------------------------ reading

    public static Sheet read(String fileName, byte[] bytes, int maxRows) {
        if (bytes == null || bytes.length == 0) throw new FileFormatException("The file is empty.");
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        boolean excel = name.endsWith(".xlsx") || name.endsWith(".xls") || (bytes.length > 3 && bytes[0] == 'P' && bytes[1] == 'K');
        return excel ? readExcel(bytes, maxRows) : readCsv(bytes, maxRows);
    }

    static Sheet readCsv(byte[] bytes, int maxRows) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) text = text.substring(1);
        try (Reader reader = new java.io.StringReader(text);
             CSVParser parser = CSVFormat.DEFAULT.withFirstRecordAsHeader().withIgnoreEmptyLines().withTrim().parse(reader)) {
            List<String> raw = parser.getHeaderNames();
            List<String> keys = raw.stream().map(LegacyTraderFile::headerKey).toList();
            List<Row> rows = new ArrayList<>();
            for (CSVRecord rec : parser) {
                if (rows.size() >= maxRows) throw new FileFormatException("The file has more than " + maxRows + " rows. Split it into smaller files.");
                Map<String, String> values = new LinkedHashMap<>();
                for (int i = 0; i < raw.size() && i < rec.size(); i++) values.put(keys.get(i), rec.get(i));
                if (values.values().stream().allMatch(v -> v == null || v.isBlank())) continue;
                rows.add(new Row((int) rec.getRecordNumber() + 1, values));
            }
            return new Sheet(keys, rows);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            throw new FileFormatException("The CSV file could not be read: " + e.getMessage());
        }
    }

    static Sheet readExcel(byte[] bytes, int maxRows) {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (wb.getNumberOfSheets() == 0) throw new FileFormatException("The Excel file has no sheet.");
            org.apache.poi.ss.usermodel.Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter(Locale.ENGLISH);
            FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();
            org.apache.poi.ss.usermodel.Row header = sheet.getRow(sheet.getFirstRowNum());
            if (header == null) throw new FileFormatException("The Excel sheet has no header row.");
            List<String> keys = new ArrayList<>();
            for (int c = 0; c < header.getLastCellNum(); c++) keys.add(headerKey(cellText(header.getCell(c), fmt, eval)));
            List<Row> rows = new ArrayList<>();
            for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                org.apache.poi.ss.usermodel.Row row = sheet.getRow(r);
                if (row == null) continue;
                Map<String, String> values = new LinkedHashMap<>();
                for (int c = 0; c < keys.size(); c++) values.put(keys.get(c), cellText(row.getCell(c), fmt, eval));
                if (values.values().stream().allMatch(v -> v == null || v.isBlank())) continue;
                if (rows.size() >= maxRows) throw new FileFormatException("The file has more than " + maxRows + " rows. Split it into smaller files.");
                rows.add(new Row(r + 1, values));
            }
            return new Sheet(keys, rows);
        } catch (IOException | RuntimeException e) {
            if (e instanceof FileFormatException f) throw f;
            throw new FileFormatException("The Excel file could not be read: " + e.getMessage());
        }
    }

    private static String cellText(Cell cell, DataFormatter fmt, FormulaEvaluator eval) {
        if (cell == null) return null;
        CellType type = cell.getCellType() == CellType.FORMULA ? eval.evaluateFormulaCell(cell) : cell.getCellType();
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return cell.getDateCellValue().toInstant().atZone(ZoneId.systemDefault()).toLocalDate().toString();
            }
            return new BigDecimal(Double.toString(cell.getNumericCellValue())).stripTrailingZeros().toPlainString();
        }
        String s = fmt.formatCellValue(cell, eval);
        return s == null ? null : s.trim();
    }

    public static byte[] templateCsv() {
        String header = String.join(",", COLUMNS);
        String example = "BBNR/2019/0045,Sri Lakshmi Silk Traders,Raw Silk,12-06-2019,Ramaiah,9845012345,"
                + "\"No 12, Silk Market Road, Ramanagara\",Ramanagara,,500,CH-2019-778,29ABCDE1234F1Z5,Godown at RMG,Raw Silk";
        return ("﻿" + header + "\r\n" + example + "\r\n").getBytes(StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ parsing

    public static Outcome parse(Map<String, String> raw, LocalDate today) {
        List<String> errors = new ArrayList<>();
        String licence = text(raw, "legacy_licence_number", 100, errors, true);
        String name = text(raw, "trader_name", 100, errors, true);
        String type = text(raw, "trader_type", 100, errors, true);
        String father = text(raw, "father_name", 100, errors, false);
        String mobile = text(raw, "mobile_number", 15, errors, false);
        String address = text(raw, "address", 500, errors, false);
        String district = text(raw, "district", 100, errors, false);
        String market = text(raw, "market", 100, errors, false);
        String challan = text(raw, "challan_number", 100, errors, false);
        String gst = text(raw, "gst_number", 50, errors, false);
        String premises = text(raw, "premises_description", 500, errors, false);
        String silkType = text(raw, "silk_type", 100, errors, false);

        if (name != null && !name.matches("^[\\p{L}\\p{M}0-9 .&'()/,-]+$")) {
            errors.add("trader_name '" + name + "' has characters that are not allowed.");
        }
        if (licence != null && licenceKey(licence).isEmpty()) errors.add("legacy_licence_number is required.");

        LocalDate issued = null;
        String dateText = value(raw, "licence_issue_date");
        if (dateText == null) {
            errors.add("licence_issue_date is required.");
        } else {
            issued = parseDate(dateText);
            if (issued == null) errors.add("licence_issue_date '" + dateText + "' is not a valid date (use dd-MM-yyyy or yyyy-MM-dd).");
            else if (today != null && issued.isAfter(today)) errors.add("licence_issue_date " + dateText + " is in the future.");
        }

        if (mobile != null) {
            mobile = mobile.replaceAll("[\\s-]", "").replaceFirst("^(\\+91|91)(?=\\d{10}$)", "");
            if (!mobile.matches("[6-9]\\d{9}")) errors.add("mobile_number '" + value(raw, "mobile_number") + "' is not a valid 10-digit mobile number.");
        }
        if (gst != null) {
            gst = gst.toUpperCase(Locale.ROOT).replaceAll("\\s", "");
            if (!gst.matches("[0-9]{2}[A-Z0-9]{13}")) errors.add("gst_number '" + value(raw, "gst_number") + "' is not a valid 15-character GSTIN.");
        }

        BigDecimal fee = null;
        String feeText = value(raw, "licence_fee");
        if (feeText != null) {
            try {
                fee = new BigDecimal(feeText.replace(",", ""));
                if (fee.signum() < 0) errors.add("licence_fee cannot be negative.");
            } catch (NumberFormatException e) {
                errors.add("licence_fee '" + feeText + "' is not a number.");
            }
        }

        if (!errors.isEmpty()) return new Outcome(null, errors);
        return new Outcome(new Parsed(licence, licenceKey(licence), name, type, issued, father, mobile, address, district,
                market, fee, challan, gst, premises, silkType), errors);
    }

    static LocalDate parseDate(String s) {
        String t = s.trim();
        if (t.length() > 10 && t.charAt(10) == ' ') t = t.substring(0, 10);
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(t, f);
            } catch (DateTimeParseException ignored) {
                // next format
            }
        }
        return null;
    }

    private static String value(Map<String, String> raw, String key) {
        String v = raw == null ? null : raw.get(key);
        return v == null || v.trim().isEmpty() ? null : v.trim();
    }

    private static String text(Map<String, String> raw, String key, int max, List<String> errors, boolean required) {
        String v = value(raw, key);
        if (v == null) {
            if (required) errors.add(key + " is required.");
            return null;
        }
        if (v.length() > max) {
            errors.add(key + " is longer than " + max + " characters.");
            return null;
        }
        return v;
    }
}

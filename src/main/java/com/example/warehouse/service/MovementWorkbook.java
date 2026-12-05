package com.example.warehouse.service;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes three worksheets in order, one row at a time, using the JDK ZIP and XML APIs. */
final class MovementWorkbook implements AutoCloseable {
    private static final String SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String DOC_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PKG_REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final int MAX_ROWS = 1_048_576;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu");
    private static final LocalDate EXCEL_EPOCH = LocalDate.of(1899, 12, 31);
    private static final String[] NAMES = {"Приход", "Расход", "Итоги"};
    private static final String[] MOVEMENT_HEADERS = {"Дата и время (МСК)", "№ операции", "Вид операции",
            "Бренд", "Модель / тип аксессуара", "Материал", "Цвета", "Размер", "Штрихкод",
            "Склад", "Ячейка", "Количество", "Стоимость при движении, ₽", "Сумма, ₽", "Сотрудник", "Комментарий"};
    private static final String[] TOTAL_HEADERS = {"Бренд", "Модель / тип аксессуара", "Материал", "Цвета",
            "Размер", "Штрихкод", "Остаток на начало", "Приход", "Расход", "Остаток на конец",
            "Текущая стоимость за шт., ₽", "Остаток по текущей цене, ₽", "Сумма прихода, ₽", "Сумма расхода, ₽"};

    private final ZipOutputStream zip;
    private final String periodLabel;
    private final String[] names;
    private final String[] dictionaryHeaders;
    private XMLStreamWriter sheet;
    private int sheetIndex = -1;
    private int rowNumber;
    private int columns;

    MovementWorkbook(OutputStream output, StockMovementReport.Period period) throws IOException {
        this(output, NAMES, "Период: " + DATE.format(period.from()) + " — " + DATE.format(period.to()) + " (МСК)", null);
    }

    MovementWorkbook(OutputStream output, String[] headers) throws IOException {
        this(output, new String[]{"Справочник"}, null, headers);
    }

    private MovementWorkbook(OutputStream output, String[] names, String periodLabel, String[] dictionaryHeaders)
            throws IOException {
        zip = new ZipOutputStream(output, StandardCharsets.UTF_8);
        this.names = names;
        this.periodLabel = periodLabel;
        this.dictionaryHeaders = dictionaryHeaders;
        try {
            writePackage();
        } catch (IOException e) {
            zip.close();
            throw e;
        }
    }

    void row(int index, Object[] cells) throws IOException {
        try {
            advanceTo(index);
            if (rowNumber == MAX_ROWS) {
                throw new ReportTooLarge();
            }
            writeRow(cells);
        } catch (XMLStreamException e) {
            throw new IOException("Unable to write worksheet", e);
        }
    }

    void finish() throws IOException {
        try {
            advanceTo(names.length - 1);
            finishSheet();
        } catch (XMLStreamException e) {
            throw new IOException("Unable to finish workbook", e);
        }
    }

    private void advanceTo(int index) throws IOException, XMLStreamException {
        while (sheetIndex < index) {
            if (sheet != null) {
                finishSheet();
            }
            openSheet(++sheetIndex);
        }
    }

    private void openSheet(int index) throws IOException, XMLStreamException {
        String[] headers = dictionaryHeaders != null ? dictionaryHeaders : switch (index) {
            case 0 -> MOVEMENT_HEADERS;
            case 1 -> Arrays.copyOf(MOVEMENT_HEADERS, MOVEMENT_HEADERS.length + 1);
            default -> TOTAL_HEADERS;
        };
        if (index == 1) {
            headers[headers.length - 1] = "Получатель";
        }
        columns = headers.length;
        rowNumber = 0;
        zip.putNextEntry(new ZipEntry("xl/worksheets/sheet" + (index + 1) + ".xml"));
        sheet = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(zip, "UTF-8");
        sheet.writeStartDocument("UTF-8", "1.0");
        sheet.writeStartElement("worksheet");
        sheet.writeDefaultNamespace(SHEET_NS);
        sheet.writeStartElement("sheetViews");
        sheet.writeStartElement("sheetView");
        sheet.writeAttribute("workbookViewId", "0");
        sheet.writeEmptyElement("pane");
        sheet.writeAttribute("ySplit", periodLabel == null ? "1" : "2");
        sheet.writeAttribute("topLeftCell", periodLabel == null ? "A2" : "A3");
        sheet.writeAttribute("activePane", "bottomLeft");
        sheet.writeAttribute("state", "frozen");
        sheet.writeEndElement();
        sheet.writeEndElement();
        sheet.writeStartElement("cols");
        for (int i = 0; i < columns; i++) {
            String column = Integer.toString(i + 1);
            sheet.writeEmptyElement("col");
            sheet.writeAttribute("min", column);
            sheet.writeAttribute("max", column);
            sheet.writeAttribute("width", Integer.toString(Math.max(15, headers[i].length() + 4)));
            sheet.writeAttribute("customWidth", "1");
        }
        sheet.writeEndElement();
        sheet.writeStartElement("sheetData");
        if (periodLabel != null) writeRow(new Object[]{periodLabel});
        writeRow(headers);
    }

    private void finishSheet() throws XMLStreamException, IOException {
        int lastDataRow = rowNumber;
        if (periodLabel != null && lastDataRow == 2) {
            writeRow(new Object[]{sheetIndex == 2 ? "За этот период данных об остатках нет." : "За этот период движений нет."});
        }
        sheet.writeEndElement();
        sheet.writeEmptyElement("autoFilter");
        sheet.writeAttribute("ref", (periodLabel == null ? "A1:" : "A2:") + columnName(columns - 1) + lastDataRow);
        sheet.writeEndElement();
        sheet.writeEndDocument();
        sheet.flush();
        zip.closeEntry();
        sheet = null;
    }

    private void writeRow(Object[] cells) throws XMLStreamException {
        sheet.writeStartElement("row");
        sheet.writeAttribute("r", Integer.toString(++rowNumber));
        for (int i = 0; i < Math.min(cells.length, columns); i++) {
            Object value = cells[i];
            if (value == null) {
                continue;
            }
            sheet.writeStartElement("c");
            sheet.writeAttribute("r", columnName(i) + rowNumber);
            if (value instanceof LocalDateTime time && time.toLocalDate().isAfter(EXCEL_EPOCH)) {
                sheet.writeAttribute("s", "1");
                long days = ChronoUnit.DAYS.between(EXCEL_EPOCH, time.toLocalDate());
                if (days >= 60) {
                    days++; // Excel reserves serial 60 for the nonexistent February 29, 1900.
                }
                writeNumber(Double.toString(days + time.toLocalTime().toSecondOfDay() / 86_400.0));
            } else if (value instanceof Number number) {
                writeNumber(number instanceof BigDecimal decimal ? decimal.toPlainString() : number.toString());
            } else {
                // Inline strings keep barcodes as text and never interpret user content as a formula.
                sheet.writeAttribute("t", "inlineStr");
                sheet.writeStartElement("is");
                sheet.writeStartElement("t");
                sheet.writeAttribute("xml", "http://www.w3.org/XML/1998/namespace", "space", "preserve");
                sheet.writeCharacters(cellText(value.toString()));
                sheet.writeEndElement();
                sheet.writeEndElement();
            }
            sheet.writeEndElement();
        }
        sheet.writeEndElement();
    }

    private void writeNumber(String value) throws XMLStreamException {
        sheet.writeStartElement("v");
        sheet.writeCharacters(value);
        sheet.writeEndElement();
    }

    private static String columnName(int index) {
        return Character.toString('A' + index); // These worksheets have fewer than 26 columns.
    }

    private static String cellText(String value) {
        var result = new StringBuilder(Math.min(value.length(), 32_767));
        for (int offset = 0; offset < value.length();) {
            int cp = value.codePointAt(offset);
            int length = Character.charCount(cp);
            if (result.length() + length > 32_767) {
                break;
            }
            if (cp == 9 || cp == 10 || cp == 13 || (cp >= 32 && cp <= 0xD7FF)
                    || (cp >= 0xE000 && cp <= 0xFFFD) || cp >= 0x10000) {
                result.appendCodePoint(cp);
            }
            offset += length;
        }
        return result.toString();
    }

    private void writePackage() throws IOException {
        var types = new StringBuilder("""
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
                """);
        var book = new StringBuilder("<workbook xmlns=\"" + SHEET_NS + "\" xmlns:r=\"" + DOC_REL
                + "\"><bookViews><workbookView/></bookViews><sheets>");
        var links = new StringBuilder("<Relationships xmlns=\"" + PKG_REL + "\">");
        for (int i = 0; i < names.length; i++) {
            int id = i + 1;
            String path = "worksheets/sheet" + id + ".xml";
            types.append("<Override PartName=\"/xl/").append(path)
                    .append("\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            book.append("<sheet name=\"").append(names[i]).append("\" sheetId=\"").append(id)
                    .append("\" r:id=\"rId").append(id).append("\"/>");
            links.append(relationship(id, "worksheet", path));
        }
        part("[Content_Types].xml", types.append("</Types>").toString());
        part("_rels/.rels", "<Relationships xmlns=\"" + PKG_REL + "\">"
                + relationship(1, "officeDocument", "xl/workbook.xml") + "</Relationships>");
        part("xl/workbook.xml", book.append("</sheets></workbook>").toString());
        part("xl/_rels/workbook.xml.rels",
                links.append(relationship(names.length + 1, "styles", "styles.xml")).append("</Relationships>").toString());
        part("xl/styles.xml", """
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <numFmts count="1"><numFmt numFmtId="164" formatCode="dd.mm.yyyy hh:mm:ss"/></numFmts>
                  <fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts>
                  <fills count="2"><fill><patternFill patternType="none"/></fill>
                    <fill><patternFill patternType="gray125"/></fill></fills>
                  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                  <cellXfs count="2">
                    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                    <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                  </cellXfs>
                  <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>
                """);
    }

    private static String relationship(int id, String type, String target) {
        return "<Relationship Id=\"rId" + id + "\" Type=\"" + DOC_REL + "/" + type
                + "\" Target=\"" + target + "\"/>";
    }

    private void part(String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }

    static final class ReportTooLarge extends RuntimeException {
        ReportTooLarge() {
            super("Отчёт не помещается на лист Excel. Выберите более короткий период.");
        }
    }
}

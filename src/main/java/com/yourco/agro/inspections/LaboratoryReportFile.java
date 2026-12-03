package com.yourco.agro.inspections;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

record LaboratoryReportFile(String name, byte[] bytes) {
  static final int MAX_BYTES = 10 * 1024 * 1024;
  private static final Pattern HEADER = Pattern.compile("%PDF-(?:1\\.[0-7]|2\\.0)[\\r\\n]");
  private static final Pattern END = Pattern.compile("startxref\\s+([0-9]{1,10})\\s+%%EOF\\s*\\z");
  private static final Pattern XREF_TABLE = Pattern.compile("xref\\s+\\d+\\s+\\d+\\s");
  private static final Pattern INDIRECT_OBJECT = Pattern.compile("\\d+\\s+\\d+\\s+obj\\s*<<");
  private static final Pattern XREF_TYPE = Pattern.compile("/Type\\s*/XRef(?=[\\s/<>()\\[\\]%])");

  static LaboratoryReportFile read(String fileName, String contentType, long size, InputStream input) throws IOException {
    if (size <= 0) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona un informe PDF con contenido");
    }
    if (size > MAX_BYTES) {
      throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El informe debe pesar como máximo 10 MiB");
    }
    if (!"application/pdf".equalsIgnoreCase(contentType)) {
      throw invalidPdf();
    }
    String name = fileName == null ? "" : fileName.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1).strip();
    if (!name.toLowerCase(Locale.ROOT).endsWith(".pdf") || name.length() > 250 || name.chars().anyMatch(Character::isISOControl)) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del informe debe terminar en .pdf y tener hasta 250 caracteres de texto");
    }
    byte[] bytes = input.readNBytes(MAX_BYTES + 1);
    if (bytes.length > MAX_BYTES) {
      throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El informe debe pesar como máximo 10 MiB");
    }
    if (!hasPdfStructure(bytes)) {
      throw invalidPdf();
    }
    return new LaboratoryReportFile(name, bytes);
  }

  // Check the final cross-reference offset in the original bytes, including incremental and compressed PDFs.
  private static boolean hasPdfStructure(byte[] bytes) {
    String document = new String(bytes, StandardCharsets.ISO_8859_1);
    if (!HEADER.matcher(document).lookingAt()) {
      return false;
    }
    int startxref = document.lastIndexOf("startxref");
    if (startxref < 0) {
      return false;
    }
    var end = END.matcher(document).region(startxref, document.length());
    if (!end.matches()) {
      return false;
    }
    long offset = Long.parseLong(end.group(1));
    if (offset < 9 || offset >= startxref) {
      return false;
    }
    int start = (int) offset;
    if (XREF_TABLE.matcher(document).region(start, startxref).lookingAt()) {
      int trailer = document.indexOf("trailer", start);
      return trailer >= 0 && trailer < startxref;
    }
    int stream = document.indexOf("stream", start);
    return stream > start && stream < startxref && INDIRECT_OBJECT.matcher(document).region(start, stream).lookingAt()
      && XREF_TYPE.matcher(document).region(start, stream).find();
  }

  private static ResponseStatusException invalidPdf() {
    return new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Selecciona un informe PDF válido");
  }
}

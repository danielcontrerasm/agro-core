package com.yourco.agro.media;

import com.yourco.agro.auth.FarmAccess;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class PhotoService {
  public static final int MAX_BYTES = 10 * 1024 * 1024;
  private static final long MAX_PIXELS = 24_000_000;
  private final PhotoAssetRepository photos;
  private final FarmAccess access;

  public record Target(Long eventId, Long inspectionId, Long treatmentId, Long analysisId) {}
  public record Photo(String id, Long eventId, Long inspectionId, Long treatmentId, Long analysisId, String originalName,
    String contentType, int sizeBytes, Long createdByUserId, Instant createdAt) {}
  public record Content(Photo photo, byte[] bytes) {}
  private record SampleScope(long farmId, long authorId) {}
  private record Image(byte[] bytes, String contentType) {}

  public PhotoService(PhotoAssetRepository photos, FarmAccess access) { this.photos = photos; this.access = access; }

  private void authorize(Target target, boolean write) {
    Long eventId = target.eventId();
    Long inspectionId = target.inspectionId();
    Long treatmentId = target.treatmentId();
    Long analysisId = target.analysisId();
    int targetCount = (eventId == null ? 0 : 1) + (inspectionId == null ? 0 : 1) + (analysisId == null ? 0 : 1);
    if (targetCount != 1 || (treatmentId != null && inspectionId == null)) {
      throw error(HttpStatus.BAD_REQUEST, "Indica un evento, una inspección o una muestra. El tratamiento requiere inspección");
    }
    if (eventId != null) {
      access.require(access.eventFarm(eventId), false);
      if (write) photos.lockEvent(eventId);
    } else if (analysisId != null) {
      authorizeSample(analysisId, write);
    } else {
      Long farmId = photos.findInspectionFarmId(inspectionId).stream().findFirst()
        .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Inspección no encontrada"));
      access.require(farmId, false);
      if (write) {
        var canceled = photos.lockInspectionCanceledAt(inspectionId).orElse(null);
        if (canceled != null) throw error(HttpStatus.CONFLICT, "La inspección está anulada");
      }
      if (treatmentId != null && photos.countInspectionTreatments(treatmentId, inspectionId) == 0) throw error(HttpStatus.BAD_REQUEST, "El tratamiento no pertenece a esta inspección");
    }
  }

  private void authorizeSample(long analysisId, boolean write) {
    var scope = photos.findSampleScope(analysisId).stream()
      .map(row -> new SampleScope(row.farmId(), row.authorId())).findFirst().orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Muestra no encontrada"));
    access.require(scope.farmId(), false);
    if (write && scope.authorId() != access.userId()) access.requireAgronomic(scope.farmId());
  }

  @Transactional
  public Photo upload(Target target, MultipartFile file) {
    authorize(target, true);
    var image = decode(file);
    String original = file.getOriginalFilename() == null ? "foto" : file.getOriginalFilename().replace('\\', '/');
    original = original.substring(original.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
    if (original.isBlank()) original = "foto";
    if (original.length() > 250) original = original.substring(original.length() - 250);
    String id = UUID.randomUUID().toString();
    var photo = new PhotoAsset();
    photo.setId(id);
    photo.setEventId(target.eventId());
    photo.setInspectionId(target.inspectionId());
    photo.setTreatmentId(target.treatmentId());
    photo.setAnalysisId(target.analysisId());
    photo.setOriginalName(original);
    photo.setContentType(image.contentType());
    photo.setSizeBytes(image.bytes().length);
    photo.setImageData(image.bytes());
    photo.setCreatedByUserId(access.userId());
    // Leaves created_at to the database default, as the photo timestamp always came from the database clock.
    photo.setCreatedAt(null);
    photos.saveAndFlush(photo);
    return get(id);
  }

  public List<Photo> list(Target target) {
    authorize(target, false);
    Long eventId = target.eventId();
    Long inspectionId = target.inspectionId();
    Long treatmentId = target.treatmentId();
    if (eventId != null) return toPhotos(photos.findEventPhotos(eventId));
    if (target.analysisId() != null) return toPhotos(photos.findAnalysisPhotos(target.analysisId()));
    if (treatmentId != null) return toPhotos(photos.findTreatmentPhotos(inspectionId, treatmentId));
    return toPhotos(photos.findInspectionPhotos(inspectionId));
  }

  public Photo get(String id) {
    var photo = toPhotos(photos.findPhoto(id)).stream().findFirst()
      .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "Foto no encontrada"));
    authorize(new Target(photo.eventId(), photo.inspectionId(), photo.treatmentId(), photo.analysisId()), false);
    return photo;
  }

  @Transactional(readOnly = true)
  public Content content(String id) {
    var photo = get(id);
    return new Content(photo, photos.findImageData(id).orElse(null));
  }

  private static List<Photo> toPhotos(List<PhotoAssetRepository.PhotoView> rows) {
    return rows.stream().map(row -> new Photo(row.id(), row.eventId(), row.inspectionId(), row.treatmentId(),
      row.analysisId(), row.originalName(), row.contentType(), row.sizeBytes(), row.createdByUserId(), row.createdAt()))
      .toList();
  }

  private Image decode(MultipartFile file) {
    if (file.isEmpty()) throw error(HttpStatus.BAD_REQUEST, "Selecciona una foto");
    if (file.getSize() > MAX_BYTES) throw error(HttpStatus.PAYLOAD_TOO_LARGE, "Cada foto debe pesar como máximo 10 MB");
    try {
      return decode(file.getBytes());
    } catch (IOException | IllegalArgumentException exception) {
      throw unreadable();
    }
  }

  private Image decode(byte[] bytes) throws IOException {
    try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
      var readers = ImageIO.getImageReaders(input);
      if (!readers.hasNext()) throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "La foto debe ser JPEG o PNG válido");
      var reader = readers.next();
      try {
        String format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
        if (!List.of("jpeg", "jpg", "png").contains(format)) throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Solo se admiten fotos JPEG y PNG");
        if (!format.equals("png") && !hasJpegEnd(bytes)) throw unreadable();
        reader.setInput(input, true, true);
        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
        if (pixels < 1 || pixels > MAX_PIXELS) throw error(HttpStatus.BAD_REQUEST, "La foto debe tener como máximo 24 megapíxeles");
        var decoded = reader.read(0);
        var output = new ByteArrayOutputStream();
        String outputFormat = format.equals("png") ? "png" : "jpeg";
        if (!ImageIO.write(decoded, outputFormat, output)) throw error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "No se pudo procesar la foto");
        if (output.size() > MAX_BYTES) throw error(HttpStatus.PAYLOAD_TOO_LARGE, "La foto procesada supera los 10 MB");
        return new Image(output.toByteArray(), "image/" + outputFormat);
      } finally { reader.dispose(); }
    }
  }

  // The decoder fills the missing part of a cut JPEG with gray instead of failing.
  // Metadata can hold a complete thumbnail, so the end marker is searched after the main image data begins.
  private static boolean hasJpegEnd(byte[] bytes) {
    int position = 2;
    while (position + 3 < bytes.length) {
      int marker = bytes[position + 1] & 0xff;
      if ((bytes[position] & 0xff) != 0xff || marker == 0xff) {
        position++;
      } else if (marker == 0xda) {
        break;
      } else {
        position += 2 + ((bytes[position + 2] & 0xff) << 8 | bytes[position + 3] & 0xff);
      }
    }
    for (int index = position; index + 1 < bytes.length; index++) {
      if ((bytes[index] & 0xff) == 0xff && (bytes[index + 1] & 0xff) == 0xd9) return true;
    }
    return false;
  }

  private ResponseStatusException unreadable() {
    return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "No se pudo leer la imagen; selecciona un JPEG o PNG válido");
  }

  private ResponseStatusException error(HttpStatus status, String message) { return new ResponseStatusException(status, message); }
}

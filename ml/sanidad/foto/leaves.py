"""Fotos de hojas: lectura, grupos de copias parecidas y descriptores."""
from hashlib import sha256
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps
from scipy.sparse.csgraph import connected_components

CLASSES = ("healthy", "cordana", "sigatoka")
SIZE = 224
SUFFIXES = {".jpg", ".jpeg", ".png"}


def list_photos(root, folders):
    """Devuelve (ruta, clase). `folders` asocia cada carpeta con una clase."""
    return [(path, label) for folder, label in sorted(folders.items())
            for path in sorted((Path(root) / folder).rglob("*")) if path.suffix.lower() in SUFFIXES]


def read_photo(path):
    """RGB de 224 × 224. Se deforma igual que en BananaLSD, sin recortar."""
    with Image.open(path) as image:
        image.draft("RGB", (SIZE * 2, SIZE * 2))
        return np.asarray(ImageOps.exif_transpose(image).convert("RGB").resize((SIZE, SIZE), Image.Resampling.BILINEAR, reducing_gap=3))


def file_hash(path):
    return sha256(Path(path).read_bytes()).hexdigest()


def flips(photos):
    """La foto y sus tres reflejos. BananaLSD trae hojas repetidas y volteadas."""
    return [photos, photos[:, :, ::-1], photos[:, ::-1], photos[:, ::-1, ::-1]]


def group_duplicates(embeddings, similarity):
    """Agrupa fotos de una misma hoja, también en cadena.

    `embeddings` tiene los descriptores de cada versión que devuelve `flips`.
    """
    unit = [rows / np.linalg.norm(rows, axis=1, keepdims=True) for rows in embeddings]
    closest = np.max([unit[0] @ rows.T for rows in unit], axis=0)
    return connected_components(np.maximum(closest, closest.T) >= similarity, directed=False)[1]


def color_features(photos):
    """Referencia simple: histograma de color de toda la foto, sin formas."""
    rows = []
    for photo in photos:
        hsv = np.asarray(Image.fromarray(photo).convert("HSV"))
        rows.append(np.concatenate([np.histogram(hsv[..., channel], bins=16, range=(0, 256))[0] for channel in range(3)]))
    return np.sqrt(np.array(rows) / (SIZE * SIZE))


def hide_center(photos):
    """Tapa el 64 % central. Si aún se acierta, el fondo delata la clase."""
    hidden = photos.copy()
    edge = SIZE // 10
    hidden[:, edge:-edge, edge:-edge] = 128
    return hidden

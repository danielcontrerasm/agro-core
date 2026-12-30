"""Evalúa y exporta el modelo de enfermedades por foto.

python -B ml/sanidad/foto/experiment.py --bananalsd CARPETA --peru CARPETA
"""
import argparse
import json
from pathlib import Path

import keras
import numpy as np
from joblib import Parallel, delayed

from evaluate import SEEDS, abstention, classifier, out_of_fold, scores
from leaves import CLASSES, SIZE, color_features, file_hash, flips, group_duplicates, hide_center, list_photos, read_photo

ROOT = Path(__file__).resolve().parents[3]
UNKNOWN = len(CLASSES)  # Pestalotiopsis solo existe en Bangladesh y no se entrena.
BANANALSD = {"healthy": 0, "cordana": 1, "sigatoka": 2, "pestalotiopsis": UNKNOWN}
PERU = {"sanas": 0, "cordana": 1, "sigatoka": 2}
# Se eligió mirando pares de fotos, antes de evaluar ningún modelo.
SIMILARITY = 0.86
MINIMUM = 0.9
NETWORKS = {"small": keras.applications.MobileNetV3Small, "large": keras.applications.MobileNetV3Large}
EXPORTED = "large"


def load(root, folders):
    """Fotos únicas. Descarta copias exactas y las que tienen dos etiquetas."""
    found = list_photos(root, folders)
    hashes = [file_hash(path) for path, _ in found]
    labels_of = {}
    for value, (_, label) in zip(hashes, found):
        labels_of.setdefault(value, set()).add(label)
    kept = {}
    for value, item in zip(hashes, found):
        if len(labels_of[value]) == 1:
            kept.setdefault(value, item)
    paths = [path for path, _ in kept.values()]
    photos = np.array(Parallel(4, prefer="threads")(delayed(read_photo)(path) for path in paths))
    counts = {"files": len(found), "conflicting": sum(len(value) > 1 for value in labels_of.values()), "kept": len(kept)}
    return photos, np.array([label for _, label in kept.values()]), counts


def embed(model, photos):
    return model.predict(photos.astype("float32"), batch_size=32, verbose=0)


def per_class(labels, groups):
    names = (*CLASSES, "pestalotiopsis")
    return {name: {"photos": int(np.sum(labels == index)), "leaves": len(set(groups[labels == index]))}
            for index, name in enumerate(names) if np.any(labels == index)}


def repeated(features, labels, groups):
    """Un resultado por semilla."""
    runs = Parallel(4)(delayed(out_of_fold)(features, labels, groups, seed, len(CLASSES)) for seed in SEEDS)
    return [scores(labels, run.argmax(axis=1), len(CLASSES)) for run in runs]


def transfer(train, train_labels, test, test_labels):
    """Entrena con un país y prueba con el otro."""
    probabilities = classifier().fit(train, train_labels).predict_proba(test)
    return {**scores(test_labels, probabilities.argmax(axis=1), len(CLASSES)),
            "confident": abstention(test_labels, probabilities, MINIMUM)}


def export(model, fitted, path):
    """Une red y clasificador en un ONNX que recibe la foto sin normalizar."""
    scaler, regression = fitted[0], fitted[1]
    dense = keras.layers.Dense(len(CLASSES), activation="softmax", dtype="float32")
    full = keras.Model(model.input, dense(model.output))
    weights = regression.coef_ / scaler.scale_
    dense.set_weights([weights.T, regression.intercept_ - weights @ scaler.mean_])
    full(np.zeros((1, SIZE, SIZE, 3), "float32"))
    path.parent.mkdir(parents=True, exist_ok=True)
    full.export(path, format="onnx", verbose=False)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--bananalsd", required=True, help="carpeta OriginalSet de BananaLSD")
    parser.add_argument("--peru", required=True, help="carpeta con sigatoka, cordana y sanas")
    parser.add_argument("--model", type=Path, default=ROOT / "frontend/public/models/leaf-disease.onnx")
    parser.add_argument("--summary", type=Path, default=ROOT / "frontend/src/lib/leafDisease.json")
    parser.add_argument("--metrics", type=Path, default=ROOT / "build/sanidad-foto/metrics.json")
    options = parser.parse_args()

    models = {name: build(include_top=False, pooling="avg", input_shape=(SIZE, SIZE, 3)) for name, build in NETWORKS.items()}
    photos, labels, features, groups, counts = {}, {}, {}, {}, {}
    for country, root, folders in (("bangladesh", options.bananalsd, BANANALSD), ("peru", options.peru, PERU)):
        photos[country], labels[country], counts[country] = load(root, folders)
        versions = [embed(models["large"], version) for version in flips(photos[country])]
        groups[country] = group_duplicates(versions, SIMILARITY)
        counts[country]["classes"] = per_class(labels[country], groups[country])
        features[country] = {
            "large": versions[0], "small": embed(models["small"], photos[country]),
            "color": color_features(photos[country]), "border": embed(models["large"], hide_center(photos[country])),
        }

    known = labels["bangladesh"] != UNKNOWN
    unknown = {name: values[~known] for name, values in features["bangladesh"].items()}
    features["bangladesh"] = {name: values[known] for name, values in features["bangladesh"].items()}
    labels["bangladesh"], groups["bangladesh"] = labels["bangladesh"][known], groups["bangladesh"][known]
    both = np.concatenate([labels["bangladesh"], labels["peru"]])
    # Las hojas de cada país llevan números de grupo distintos.
    all_groups = np.concatenate([groups["bangladesh"], groups["peru"] + groups["bangladesh"].max() + 1])

    results = {"counts": counts, "seeds": list(SEEDS), "methods": {}}
    for name in features["peru"]:
        first, second = features["bangladesh"][name], features["peru"][name]
        joined = np.concatenate([first, second])
        fitted = classifier().fit(joined, both)
        strange = fitted.predict_proba(unknown[name])
        results["methods"][name] = {
            "mixed": repeated(joined, both, all_groups),
            "toPeru": transfer(first, labels["bangladesh"], second, labels["peru"]),
            "toBangladesh": transfer(second, labels["peru"], first, labels["bangladesh"]),
            "unknownConfident": float(np.mean(strange.max(axis=1) >= MINIMUM)),
        }
        if name == EXPORTED:
            export(models[name], fitted, options.model)
    results["majority"] = {"mixed": float(np.mean(both == np.bincount(both).argmax()))}
    for name, country, source in (("toPeru", "peru", "bangladesh"), ("toBangladesh", "bangladesh", "peru")):
        results["majority"][name] = float(np.mean(labels[country] == np.bincount(labels[source]).argmax()))

    options.metrics.parent.mkdir(parents=True, exist_ok=True)
    options.metrics.write_text(json.dumps(results, indent=1))
    rows = {"majority": results["majority"]}
    for name, method in results["methods"].items():
        rows[name] = {"mixed": float(np.mean([run["accuracy"] for run in method["mixed"]])),
                      "toPeru": method["toPeru"]["accuracy"], "toBangladesh": method["toBangladesh"]["accuracy"]}
    own = results["methods"][EXPORTED]
    summary = {
        "classes": CLASSES, "minimum": MINIMUM, "exported": EXPORTED, "seeds": len(SEEDS),
        "photos": {country: int(len(values)) for country, values in labels.items()}, "methods": rows,
        "sigatokaRecall": {name: own[name]["recall"][2] for name in ("toPeru", "toBangladesh")},
        "confident": {name: own[name]["confident"] for name in ("toPeru", "toBangladesh")},
        "unknown": {"photos": int(np.sum(~known)), "confident": own["unknownConfident"]},
    }
    options.summary.write_text(json.dumps(summary, indent=1) + "\n")
    print(json.dumps(summary, indent=1))


if __name__ == "__main__":
    main()

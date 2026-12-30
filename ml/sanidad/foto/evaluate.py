"""Validación cruzada por grupos de fotos parecidas, repetida con varias semillas."""
import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import confusion_matrix, f1_score, recall_score
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler

SEEDS = tuple(range(2026, 2036))
FOLDS = 5


def classifier():
    # La regularización se fijó antes de ver resultados.
    return make_pipeline(StandardScaler(), LogisticRegression(alpha=100, class_weight="balanced", max_iter=2000))


def out_of_fold(features, labels, groups, seed, classes):
    """Probabilidad de cada foto según un modelo que no vio su grupo."""
    result = np.zeros((len(labels), classes))
    folds = StratifiedGroupKFold(FOLDS, shuffle=True, random_state=seed)
    for train, test in folds.split(features, labels, groups):
        result[test] = classifier().fit(features[train], labels[train]).predict_proba(features[test])
    return result


def scores(labels, predicted, classes):
    names = range(classes)
    return {
        "accuracy": float(np.mean(labels == predicted)),
        "macro_f1": float(f1_score(labels, predicted, labels=names, average="macro", zero_division=0)),
        "recall": recall_score(labels, predicted, labels=names, average=None, zero_division=0).tolist(),
        "confusion": confusion_matrix(labels, predicted, labels=names).tolist(),
    }


def abstention(labels, probabilities, minimum):
    """Qué pasa si solo se sugiere cuando la confianza alcanza `minimum`."""
    answered = probabilities.max(axis=1) >= minimum
    correct = probabilities.argmax(axis=1) == labels
    return {"minimum": float(minimum), "answered": float(answered.mean()),
            "accuracy": float(correct[answered].mean()) if answered.any() else None}

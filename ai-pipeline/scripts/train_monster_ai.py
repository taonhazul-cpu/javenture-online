"""Analyzes CombatDeathLog JSONL telemetry and updates monster Utility AI weights."""

import json
from collections import defaultdict
from pathlib import Path

DEFAULT_WEIGHTS = {
    "slime_green": {
        "wChase": 1.0,
        "wFlank": 0.2,
        "wDodgeProjectile": 0.1,
        "wCallAlly": 0.6,
        "wFocusLowHp": 0.2,
        "wRetreat": 0.1,
    },
    "goblin_scout": {
        "wChase": 0.8,
        "wFlank": 0.9,
        "wDodgeProjectile": 0.6,
        "wCallAlly": 0.5,
        "wFocusLowHp": 0.7,
        "wRetreat": 0.3,
    },
}


def clamp_weight(val: float) -> float:
    return round(max(0.0, min(2.0, val)), 3)


def analyze_and_train(log_path: Path, model_out_path: Path) -> dict:
    stats = defaultdict(lambda: {"total": 0, "ranged": 0, "melee": 0})

    if log_path.exists():
        for line in log_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line:
                continue
            record = json.loads(line)
            species = record.get("speciesId", "slime_green")
            cause = record.get("causeOfDeath", "MELEE")
            stats[species]["total"] += 1
            if cause == "RANGED":
                stats[species]["ranged"] += 1
            else:
                stats[species]["melee"] += 1

    updated_models = {}
    for species, base in DEFAULT_WEIGHTS.items():
        w = dict(base)
        s = stats.get(species)
        adaptation_level = 1
        if s and s["total"] > 0:
            ranged_ratio = s["ranged"] / s["total"]
            if ranged_ratio > 0.5:
                w["wDodgeProjectile"] = clamp_weight(w["wDodgeProjectile"] + 0.35)
                w["wFlank"] = clamp_weight(w["wFlank"] + 0.25)
                w["wChase"] = clamp_weight(w["wChase"] - 0.15)
            else:
                w["wCallAlly"] = clamp_weight(w["wCallAlly"] + 0.25)
                w["wRetreat"] = clamp_weight(w["wRetreat"] + 0.20)
            adaptation_level = 1 + min(10, s["total"] // 3)

        updated_models[species] = {
            "adaptationLevel": adaptation_level,
            "deathsAnalyzed": s["total"] if s else 0,
            "weights": w,
        }

    model_out_path.parent.mkdir(parents=True, exist_ok=True)
    model_out_path.write_text(json.dumps(updated_models, indent=2), encoding="utf-8")
    return updated_models


def main() -> None:
    base_dir = Path(__file__).resolve().parent.parent
    log_path = base_dir / "output" / "logs" / "combat_deaths.jsonl"
    model_out_path = base_dir / "output" / "models" / "monster_weights.json"
    result = analyze_and_train(log_path, model_out_path)
    print(f"[ai-pipeline] Updated monster weights saved to {model_out_path}")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()

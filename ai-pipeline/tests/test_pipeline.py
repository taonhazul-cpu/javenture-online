import json
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent.parent / "scripts"
sys.path.insert(0, str(SCRIPTS_DIR))

from train_monster_ai import analyze_and_train  # noqa: E402


class AiPipelineTests(unittest.TestCase):
    def test_train_monster_ai_adapts_to_ranged_deaths(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            log_file = tmp_path / "combat_deaths.jsonl"
            out_file = tmp_path / "monster_weights.json"

            records = [
                {"speciesId": "goblin_scout", "causeOfDeath": "RANGED", "distanceAtDeath": 110.0},
                {"speciesId": "goblin_scout", "causeOfDeath": "RANGED", "distanceAtDeath": 120.0},
                {"speciesId": "goblin_scout", "causeOfDeath": "RANGED", "distanceAtDeath": 95.0},
            ]
            log_file.write_text("\n".join(json.dumps(r) for r in records), encoding="utf-8")

            result = analyze_and_train(log_file, out_file)
            self.assertTrue(out_file.exists())
            goblin = result["goblin_scout"]
            self.assertEqual(goblin["deathsAnalyzed"], 3)
            self.assertGreater(goblin["weights"]["wDodgeProjectile"], 0.6)
            self.assertGreater(goblin["weights"]["wFlank"], 0.9)


if __name__ == "__main__":
    unittest.main()

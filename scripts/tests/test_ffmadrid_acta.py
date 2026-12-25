import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import ffmadrid_acta as acta
import ffmadrid_acta_import as imp


def side(nombre, n=5):
    return {"nombre": nombre,
            "titulares": [{"dorsal": i + 1, "nombre": f"JUGADOR {i}"} for i in range(n)],
            "suplentes": []}


class ActaTest(unittest.TestCase):
    def test_norm_name_quita_acentos(self):
        # Regresión: unicodedata no estaba importado y crasheaba con goles.
        self.assertEqual(acta.norm_name("José Ñúñez"), "JOSE NUNEZ")

    def test_parse_goals_con_plantilla(self):
        html = """>GOLES</span><table>
        <tr><td>1 - 0</td><td>JOSÉ PÉREZ (10')</td></tr></table>ESTADIO"""
        goals = acta.parse_goals(html, "REAL LISIADOS", "RIVAL",
                                 [{"nombre": "PÉREZ, JOSÉ"}], [])
        self.assertEqual(len(goals), 1)
        self.assertEqual(goals[0]["equipo"], "local")

    def test_select_our_side_fail_closed(self):
        with self.assertRaises(ValueError):
            imp.select_our_side({"local": side("OTRO"), "visitante": side("RIVAL")})
        name, data, flag = imp.select_our_side(
            {"local": side("RIVAL"), "visitante": side("REAL LISIADOS FS")})
        self.assertEqual((name, flag), ("visitante", "visitante"))

    def test_validate_acta_umbral_y_rival(self):
        a = {"jornada": 3, "local": side("REAL LISIADOS", 4),
             "visitante": side("RIVAL CF")}
        with self.assertRaises(ValueError):
            imp.validate_acta(a, a["local"], {"jornada": 3, "rival": "RIVAL CF"})
        a["local"] = side("REAL LISIADOS", 5)
        imp.validate_acta(a, a["local"], {"jornada": 3, "rival": "RIVAL CF"})
        with self.assertRaises(ValueError):
            imp.validate_acta(a, a["local"], {"jornada": 3, "rival": "OTRO EQUIPO"})

    def test_find_match_sin_fallback(self):
        resp = Mock()
        resp.json.return_value = {"content": [
            {"id": 1, "competitionId": 7, "jornada": 3, "rival": "OTRO"}]}
        resp.raise_for_status.return_value = None
        a = {"jornada": 3, "local": side("REAL LISIADOS"),
             "visitante": side("RIVAL CF")}
        with patch.object(imp.requests, "get", return_value=resp):
            self.assertIsNone(imp.find_match("http://x/api", "t", 7, a,
                                             {"nombre": "REAL LISIADOS"}))


if __name__ == "__main__":
    unittest.main()

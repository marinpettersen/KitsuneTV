import os
import sys

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

from backend.api import anilist as al


class _Resp:
    status_code = 200

    def __init__(self, data):
        self._d = data

    def json(self):
        return self._d


class _Client:
    def __init__(self, data):
        self.data = data

    def post(self, url, json=None):
        return _Resp(self.data)


def _node(mid, title, adult=False, genres=("Action",)):
    return {"mediaRecommendation": {
        "id": mid, "title": {"english": title, "romaji": title}, "format": "TV",
        "seasonYear": 2024, "averageScore": 81, "isAdult": adult, "genres": list(genres),
        "coverImage": {"large": "https://img/x.jpg"},
    }}


def test_similar_filters_adult_and_reads_trailer(monkeypatch):
    data = {"data": {"Media": {
        "id": 1,
        "trailer": {"id": "abc123", "site": "youtube", "thumbnail": "t.jpg"},
        "recommendations": {"nodes": [
            _node(2, "Good Show"),
            _node(3, "Adult Flag", adult=True),
            _node(4, "Genre Flag", genres=("Hentai",)),
            _node(5, "Ecchi Flag", genres=("Comedy", "Ecchi")),
            {"mediaRecommendation": None},
        ]},
    }}}
    monkeypatch.setattr(al, "_get_al_client", lambda: _Client(data))
    monkeypatch.setattr(al, "_is_rate_limited", lambda: False)
    out = al.anime_similar("Some Show")
    assert out["trailer"] == {"site": "youtube", "id": "abc123", "thumbnail": "t.jpg"}
    assert [i["title"] for i in out["items"]] == ["Good Show"]
    assert out["items"][0]["score"] == 8.1


def test_similar_empty_query():
    assert al.anime_similar("  ") == {"trailer": None, "items": []}

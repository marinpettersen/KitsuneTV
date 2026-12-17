"""
ani.pm: sumber cadangan terakhir berupa embed player (iframe), dipakai bila HiAnime, Otakudesu
dan AniChan gagal. Embed dicari lewat id AniList; judul dewasa tidak pernah dipetakan
(AniList isAdult:false + genre Hentai ditolak) dan embed selalu memakai adult=0.
Dokumentasi: https://ani.pm/developers (tanpa key, tanpa akun).
"""
import os
import re
import urllib.parse

from api.anilist import ANILIST_URL, _get_al_client, _is_rate_limited, _record_rate_limit
from api.otakudesu import _is_title_match

# Beranda ani.pm kini hanya halaman "ani.pm is now anipm.pk": pakai domain kanonik barunya.
# Jalur embed sama (/embed/ani/{id}/{ep}/{sub|dub}); ANIPM_BASE tetap bisa ditimpa lewat env.
ANIPM_BASE = os.getenv("ANIPM_BASE", "https://anipm.pk").rstrip("/")

_ID_QUERY = """
query ($search: String) {
  Page(page: 1, perPage: 8) {
    media(search: $search, type: ANIME, isAdult: false, genre_not_in: ["Hentai"], sort: SEARCH_MATCH) {
      id
      idMal
      isAdult
      genres
      format
      popularity
      title { romaji english }
      synonyms
    }
  }
}
"""


def _norm(s: str) -> str:
    return re.sub(r"[^a-z0-9]", "", (s or "").lower())


def pick_anilist_id(title: str, media: list) -> int:
    """Pilih entri yang cocok judul + season. Bila beberapa cocok (mis. "Frieren" juga cocok dengan
    sinonim mini anime "Sousou no Frieren: ●● no Mahou"), utamakan judul utama yang persis sama,
    lalu format serial/film utama, lalu yang paling populer; urutan AniList tidak dipakai buta."""
    best, best_key = 0, None
    for i, m in enumerate(media or []):
        if m.get("isAdult") or "Hentai" in (m.get("genres") or []):
            continue
        t = m.get("title") or {}
        main_names = [t.get("english") or "", t.get("romaji") or ""]
        names = main_names + list(m.get("synonyms") or [])
        if not any(_is_title_match(title, n) for n in names if n):
            continue
        key = (
            any(_norm(n) == _norm(title) for n in main_names if n),
            (m.get("format") or "") in _MAIN_FORMATS,
            m.get("popularity") or 0,
            -i,
        )
        if best_key is None or key > best_key:
            best, best_key = int(m["id"]), key
    return best


_MAIN_FORMATS = {"TV", "TV_SHORT", "MOVIE", "OVA"}


def find_anilist_id(title: str) -> int:
    """Id AniList untuk judul ini, hanya bila judul + nomor season cocok (tidak pernah res[0] buta)."""
    title = (title or "").strip()
    if not title or "hentai" in title.lower() or _is_rate_limited():
        return 0
    r = _get_al_client().post(ANILIST_URL, json={"query": _ID_QUERY, "variables": {"search": title}})
    if r.status_code != 200:
        _record_rate_limit(r)
        return 0
    return pick_anilist_id(title, (r.json().get("data") or {}).get("Page", {}).get("media", []) or [])


def embed_url(anilist_id: int, ep: int, mode: str = "sub", sub: str = "id", start: int = 0) -> str:
    """URL embed resmi: /embed/ani/{id}/{ep}/{sub|dub}. sub = bahasa subtitle awal, atau "off"."""
    lang = "dub" if mode == "dub" else "sub"
    q = {"adult": "0", "autoplay": "1", "sub": sub or "id"}
    if start > 0:
        q["start"] = str(int(start))
    return f"{ANIPM_BASE}/embed/ani/{int(anilist_id)}/{max(1, int(ep))}/{lang}?{urllib.parse.urlencode(q)}"


# Halaman pemutar mandiri untuk aplikasi Android/TV (WebView). Disajikan dari backend lokal
# (asal http://127.0.0.1:8767, sama seperti versi web) karena APK tidak membawa frontend web.
# Semua parameter dibaca dari location.search oleh JS; server tidak menyisipkan apa pun.
PLAYER_HTML = r"""<!doctype html>
<html lang="id"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>ani.pm (cadangan)</title>
<style>
html,body{margin:0;height:100%;background:#000;overflow:hidden;font-family:system-ui,sans-serif}
#f{position:absolute;inset:0;width:100%;height:100%;border:0;background:#000}
#s{position:absolute;left:5%;right:5%;bottom:14%;z-index:2;display:flex;justify-content:center;pointer-events:none}
#s span{max-width:90%;padding:.2em .55em;border-radius:6px;background:rgba(0,0,0,.45);color:#fff;
  font-size:max(16px,4.2vh);font-weight:600;line-height:1.3;text-align:center;white-space:pre-line;
  text-shadow:0 1px 3px #000,0 0 2px #000}
#s span:empty{display:none}
#m{position:absolute;inset:0;display:flex;align-items:center;justify-content:center;padding:24px;
  color:#c9c5bd;font-size:16px;text-align:center}
</style></head><body>
<div id="m">Memuat cadangan ani.pm…</div>
<iframe id="f" allow="autoplay; fullscreen; encrypted-media; picture-in-picture" allowfullscreen referrerpolicy="origin" hidden></iframe>
<div id="s"><span></span></div>
<script>
(function(){
var q=new URLSearchParams(location.search), slug=q.get("slug")||"", title=q.get("title")||"",
    alt=q.get("alt")||"", ep=parseInt(q.get("ep")||"1",10)||1, mode=q.get("mode")==="dub"?"dub":"sub",
    f=document.getElementById("f"), box=document.querySelector("#s span"), msg=document.getElementById("m"),
    bridge=window.KitsuneBridge, origin="", time=parseFloat(q.get("t")||"0")||0, dur=0, cues=[], lastSave=0;
function enc(v){return encodeURIComponent(v);}
function load(sub,start){
  return fetch("/api/anipm/embed?slug="+enc(slug)+"&title="+enc(title)+"&ep="+ep+"&mode="+mode+"&sub="+enc(sub)+"&t="+Math.floor(start||0)+(alt?"&alt="+enc(alt):""))
    .then(function(r){return r.json();}).then(function(r){
      if(!r||!r.success||!r.data||!r.data.url) throw new Error((r&&r.error)||"ani.pm tidak tersedia");
      origin=r.data.origin; f.src=r.data.url; f.hidden=false; msg.hidden=true;
      f.onload=function(){try{f.focus();}catch(_){}};
    });
}
window.kitSave=function(done){
  if(!slug||(time<=0&&!done)) return;
  lastSave=Date.now();
  fetch("/api/progress",{method:"POST",headers:{"Content-Type":"application/json"},
    body:JSON.stringify({slug:slug,episode:ep,progress:Math.floor(time),duration:Math.floor(dur)})}).catch(function(){});
};
function paint(){
  var t="";
  for(var i=0;i<cues.length;i++){ if(time>=cues[i].a&&time<=cues[i].b){ t=cues[i].x; break; } }
  if(box.textContent!==t) box.textContent=t;
}
window.addEventListener("message",function(e){
  // Cukup cocokkan jendela iframe: embed bisa dialihkan ke domain lain sehingga origin berubah.
  if(!origin||e.source!==f.contentWindow) return;
  var d=e.data;
  if(typeof d==="string"){try{d=JSON.parse(d);}catch(_){return;}}
  if(!d||d.channel!=="megacloud") return;
  if(typeof d.time==="number") time=d.time;
  if(typeof d.duration==="number"&&d.duration>0) dur=d.duration;
  paint();
  if(d.event==="complete"){ window.kitSave(true); if(bridge&&bridge.onComplete) bridge.onComplete(); }
  else if(Date.now()-lastSave>5000) window.kitSave(false);
});
function vt(s){
  var m=/^(?:(\d+):)?([0-5]?\d):([0-5]\d)(?:[.,](\d{1,3}))?$/.exec((s||"").trim());
  if(!m) return -1;
  return (m[1]?+m[1]*3600:0)+(+m[2])*60+(+m[3])+(m[4]?parseInt((m[4]+"000").slice(0,3),10)/1000:0);
}
function parse(txt){
  var out=[], blocks=String(txt||"").replace(/\r\n?/g,"\n").split(/\n\s*\n/);
  blocks.forEach(function(b){
    var ls=b.split("\n"), k=0;
    while(k<ls.length&&ls[k].indexOf("-->")<0) k++;
    if(k>=ls.length) return;
    var p=ls[k].split("-->"), a=vt(p[0]), z=vt((p[1]||"").trim().split(" ")[0]);
    var x=ls.slice(k+1).join("\n").replace(/\{[^}]*\}/g,"").replace(/\N/gi,"\n").replace(/<[^>]+>/g,"").trim();
    if(a>=0&&z>a&&x) out.push({a:a,b:z,x:x});
  });
  return out;
}
// Subtitle Indonesia dari AnimeTosho/OpenSubtitles: bila ada, subtitle bawaan embed dimatikan.
function indoSubs(){
  fetch("/api/subtitles/opensubtitles?title="+enc(title)+"&slug="+enc(slug)+"&ep="+ep+"&lang=id"+(alt?"&alt_title="+enc(alt):""))
    .then(function(r){return r.json();}).then(function(res){
      var it=res&&res.success&&res.data&&res.data.items&&res.data.items[0];
      if(!it) return null;
      var prov=it.source||(String(it.id||"").indexOf("at_")===0?"AnimeTosho":"OpenSubtitles");
      return fetch("/api/player/sub_opensubtitles_merge",{method:"POST",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({file_id:it.file_id,os_url:it.url,backup_url:it.backup_url,filename:it.filename,
          cand_lang:"id",lang:"id",source:prov,base_sub_url:"",referer:"",merge_mode:"hybrid"})})
        .then(function(r){return r.json();}).then(function(m){
          if(!m||!m.success||!m.data||!m.data.url) return null;
          return fetch(m.data.url).then(function(r){return r.text();});
        });
    }).then(function(txt){
      var c=parse(txt);
      if(!c.length) return;
      cues=c; load("off",time);
      if(bridge&&bridge.onSubs) bridge.onSubs(c.length);
    }).catch(function(){});
}
// Tanpa posisi dari aplikasi: lanjutkan dari progres yang tersimpan di backend.
(q.has("t")?Promise.resolve():fetch("/api/progress?slug="+enc(slug)+"&ep="+ep).then(function(r){return r.json();})
  .then(function(p){ if(p&&p.success&&p.data&&p.data.should_resume) time=p.data.progress||0; }).catch(function(){}))
.then(function(){ return load("id",time); }).then(function(){ if(mode!=="dub") indoSubs(); }).catch(function(e){
  msg.textContent="ani.pm juga gagal: "+e.message;
  if(bridge&&bridge.onFail) bridge.onFail(e.message);
});
})();
</script></body></html>"""

#!/usr/bin/env python3
"""Generates src/main/assets/style.json: a soft, low-clutter map style for OpenFreeMap vector tiles.

Run: python3 maps/tools/make_style.py
"""
import json, os

C = {
    "land": "#F6F3EE", "residential": "#F1EEE8", "park": "#D3EBC4", "wood": "#CBE5BA", "sand": "#F3EBD3",
    "water": "#A5D2F3", "water_label": "#4B86B8", "building": "#EAE6DF", "building_line": "#DFDAD1",
    "road": "#FFFFFF", "road_case": "#DEDAD2", "major": "#FFFFFF", "major_case": "#D6D0C4",
    "hwy": "#F8D477", "hwy_case": "#E4B24E", "rail": "#D6D2CB",
    "text": "#3A3A3C", "text_dim": "#6E6E73", "halo": "#FFFFFF",
}
FONT, BOLD = ["Noto Sans Regular"], ["Noto Sans Bold"]

def lerp(stops, base=1.5):
    return ["interpolate", ["exponential", base], ["zoom"], *[v for s in stops for v in s]]

def road_filter(classes, ramp=None):
    f = ["all", ["match", ["get", "class"], classes, True, False]]
    if ramp is not None:
        f.append(["==", ["coalesce", ["get", "ramp"], 0], 1 if ramp else 0])
    return f

# (id, classes, fill, casing, width stops, minzoom)
ROADS = [
    ("service", ["service", "track"], C["road"], C["road_case"], [(13, 0.5), (16, 4), (20, 18)], 13),
    ("minor", ["minor"], C["road"], C["road_case"], [(12, 0.6), (14, 2.5), (16, 7), (20, 36)], 11),
    ("secondary", ["secondary", "tertiary"], C["major"], C["major_case"], [(9, 0.6), (12, 2), (14, 5), (16, 10), (20, 44)], 9),
    ("primary", ["primary", "trunk"], C["major"], C["major_case"], [(7, 0.6), (10, 1.6), (12, 3), (14, 7), (16, 13), (20, 52)], 7),
    ("motorway", ["motorway"], C["hwy"], C["hwy_case"], [(5, 0.6), (8, 1.4), (10, 2.5), (12, 4), (14, 8), (16, 14), (20, 56)], 5),
]

layers = [
    {"id": "background", "type": "background", "paint": {"background-color": C["land"]}},
    {"id": "residential", "type": "fill", "source": "omt", "source-layer": "landuse",
     "filter": ["==", ["get", "class"], "residential"], "paint": {"fill-color": C["residential"]}},
    {"id": "wood", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["match", ["get", "class"], ["wood", "forest"], True, False], "paint": {"fill-color": C["wood"], "fill-opacity": 0.7}},
    {"id": "grass", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["match", ["get", "class"], ["grass", "farmland"], True, False], "paint": {"fill-color": C["park"], "fill-opacity": 0.6}},
    {"id": "sand", "type": "fill", "source": "omt", "source-layer": "landcover",
     "filter": ["==", ["get", "class"], "sand"], "paint": {"fill-color": C["sand"]}},
    {"id": "park", "type": "fill", "source": "omt", "source-layer": "park", "paint": {"fill-color": C["park"]}},
    {"id": "water", "type": "fill", "source": "omt", "source-layer": "water", "paint": {"fill-color": C["water"]}},
    {"id": "waterway", "type": "line", "source": "omt", "source-layer": "waterway",
     "paint": {"line-color": C["water"], "line-width": lerp([(8, 0.5), (14, 2), (18, 6)])}},
    {"id": "building", "type": "fill", "source": "omt", "source-layer": "building", "minzoom": 15,
     "paint": {"fill-color": C["building"], "fill-outline-color": C["building_line"]}},
    {"id": "rail", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": 12,
     "filter": ["==", ["get", "class"], "rail"], "paint": {"line-color": C["rail"], "line-width": lerp([(12, 0.6), (18, 2)])}},
]

# casings first (all), then fills, so junctions blend cleanly
for rid, classes, fill, case, stops, mz in ROADS:
    w = [(z, v + max(1.0, v * 0.22)) for z, v in stops]
    layers.append({"id": f"{rid}-case", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": mz,
                   "filter": road_filter(classes), "layout": {"line-cap": "round", "line-join": "round"},
                   "paint": {"line-color": case, "line-width": lerp(w)}})
for rid, classes, fill, case, stops, mz in ROADS:
    layers.append({"id": f"{rid}", "type": "line", "source": "omt", "source-layer": "transportation", "minzoom": mz,
                   "filter": road_filter(classes), "layout": {"line-cap": "round", "line-join": "round"},
                   "paint": {"line-color": fill, "line-width": lerp(stops)}})

# --- labels (the app inserts the route line below "road-label")
name = ["coalesce", ["get", "name:en"], ["get", "name"]]
layers += [
    {"id": "water-label", "type": "symbol", "source": "omt", "source-layer": "water_name",
     "layout": {"text-field": name, "text-font": FONT, "text-size": 12},
     "paint": {"text-color": C["water_label"], "text-halo-color": C["water"], "text-halo-width": 1}},
    {"id": "road-label", "type": "symbol", "source": "omt", "source-layer": "transportation_name", "minzoom": 13,
     "filter": ["match", ["get", "class"], ["motorway", "trunk", "primary", "secondary", "tertiary", "minor"], True, False],
     "layout": {"symbol-placement": "line", "text-field": name, "text-font": FONT,
                "text-size": lerp([(13, 10), (16, 12), (18, 14)], 1.2), "text-max-angle": 30, "symbol-spacing": 320},
     "paint": {"text-color": C["text_dim"], "text-halo-color": C["halo"], "text-halo-width": 1.6}},
    {"id": "hwy-ref", "type": "symbol", "source": "omt", "source-layer": "transportation_name", "minzoom": 8,
     "filter": ["all", ["==", ["get", "class"], "motorway"], ["has", "ref"]],
     "layout": {"symbol-placement": "line", "text-field": ["get", "ref"], "text-font": BOLD, "text-size": 11,
                "symbol-spacing": 400, "text-rotation-alignment": "viewport"},
     "paint": {"text-color": "#7A5A12", "text-halo-color": C["hwy"], "text-halo-width": 3}},
    {"id": "place-minor", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 12,
     "filter": ["match", ["get", "class"], ["suburb", "neighbourhood", "quarter", "hamlet"], True, False],
     "layout": {"text-field": name, "text-font": BOLD, "text-size": 11, "text-transform": "uppercase", "text-letter-spacing": 0.08},
     "paint": {"text-color": "#8E8E93", "text-halo-color": C["halo"], "text-halo-width": 1.4}},
    {"id": "place-town", "type": "symbol", "source": "omt", "source-layer": "place", "minzoom": 8,
     "filter": ["match", ["get", "class"], ["town", "village"], True, False],
     "layout": {"text-field": name, "text-font": BOLD, "text-size": lerp([(8, 11), (14, 15)], 1.2)},
     "paint": {"text-color": C["text"], "text-halo-color": C["halo"], "text-halo-width": 1.6}},
    {"id": "place-city", "type": "symbol", "source": "omt", "source-layer": "place", "maxzoom": 14,
     "filter": ["==", ["get", "class"], "city"],
     "layout": {"text-field": name, "text-font": BOLD, "text-size": lerp([(4, 11), (10, 17)], 1.2)},
     "paint": {"text-color": C["text"], "text-halo-color": C["halo"], "text-halo-width": 1.8}},
]

style = {
    "version": 8, "name": "flip",
    "sources": {"omt": {"type": "vector", "url": "https://tiles.openfreemap.org/planet"}},
    "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
    "layers": layers,
}
out = os.path.join(os.path.dirname(__file__), "..", "src", "main", "assets", "style.json")
os.makedirs(os.path.dirname(out), exist_ok=True)
with open(out, "w") as f:
    json.dump(style, f, separators=(",", ":"))
print(f"wrote {os.path.relpath(out)} ({len(layers)} layers)")

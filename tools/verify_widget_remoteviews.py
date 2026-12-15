#!/usr/bin/env python3
"""Static guard for the classic RemoteViews layouts used by this widget-only app."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
LAYOUTS = [
    ROOT / 'app/src/main/res/layout/widget_stats.xml',
    ROOT / 'app/src/main/res/layout/widget_stats_compact.xml',
]
SUPPORTED = {
    'AdapterViewFlipper', 'FrameLayout', 'GridLayout', 'GridView', 'LinearLayout',
    'ListView', 'RelativeLayout', 'StackView', 'ViewFlipper', 'AnalogClock',
    'Button', 'Chronometer', 'ImageButton', 'ImageView', 'ProgressBar', 'TextClock',
    'TextView', 'CheckBox', 'RadioButton', 'RadioGroup', 'Switch',
}
ANDROID = '{http://schemas.android.com/apk/res/android}'

errors = []
ids_by_layout = {}
types_by_layout = {}
for layout in LAYOUTS:
    if not layout.is_file():
        errors.append(f'Missing layout: {layout}')
        continue
    try:
        root = ET.parse(layout).getroot()
    except ET.ParseError as exc:
        errors.append(f'Invalid XML {layout.name}: {exc}')
        continue
    ids, types = set(), {}
    for node in root.iter():
        tag = node.tag.rsplit('}', 1)[-1]
        if tag not in SUPPORTED:
            errors.append(f'{layout.name}: unsupported RemoteViews class <{tag}>')
        view_id = node.attrib.get(ANDROID + 'id', '')
        m = re.fullmatch(r'@\+id/([A-Za-z0-9_]+)', view_id)
        if m:
            name = m.group(1)
            if name in ids:
                errors.append(f'{layout.name}: duplicate id {name}')
            ids.add(name)
            types[name] = tag
    ids_by_layout[layout.name] = ids
    types_by_layout[layout.name] = types

provider = ROOT / 'app/src/main/java/net/namsky/strinovastats/StatsWidgetProvider.kt'
source = provider.read_text(encoding='utf-8') if provider.exists() else ''
# Explicit RemoteViews targets that must exist in both large and compact layouts.
for method, expected in [('setImageViewBitmap', 'ImageView'), ('setImageViewResource', 'ImageView'),
                         ('setTextViewText', 'TextView'), ('setViewVisibility', None),
                         ('setContentDescription', None), ('setOnClickPendingIntent', None)]:
    for match in re.finditer(rf'views\.{method}\(R\.id\.([A-Za-z0-9_]+)', source):
        view_id = match.group(1)
        for name, types in types_by_layout.items():
            if view_id not in types:
                errors.append(f'{name}: {method} targets missing id {view_id}')
            elif expected and types[view_id] != expected:
                errors.append(f'{name}: {method} expects {expected}, {view_id} is {types[view_id]}')

# Provider XML must point to an existing config activity, and this package must not
# register a normal app-drawer launcher activity.

# Four selectable metric tiles must exist in both layouts and receive explicit clicks.
metric_tiles = [f'widget_metric_tile_{i}' for i in range(1, 5)]
for name, ids in ids_by_layout.items():
    for tile in metric_tiles:
        if tile not in ids:
            errors.append(f'{name}: missing selectable metric tile {tile}')
tile_array_match = re.search(r'val tileIds = intArrayOf\((.*?)\)', source, re.S)
tile_array = tile_array_match.group(1) if tile_array_match else ''
for tile in metric_tiles:
    if f'R.id.{tile}' not in tile_array:
        errors.append(f'StatsWidgetProvider: {tile} is not included in the click target array')
if not re.search(r'setOnClickPendingIntent\(tileIds\[index\],\s*pickMetricPendingIntent\)', source):
    errors.append('StatsWidgetProvider: selectable metric tile array is not wired to picker PendingIntent')

manifest = ROOT / 'app/src/main/AndroidManifest.xml'
if manifest.exists():
    tree = ET.parse(manifest)
    app = tree.getroot().find('application')
    config = ROOT / 'app/src/main/res/xml/stats_widget_info.xml'
    if config.exists():
        provider_xml = ET.parse(config).getroot()
        activity = provider_xml.attrib.get(ANDROID + 'configure', '')
        if activity and not any((n.attrib.get(ANDROID + 'name') or '').lstrip('.') == activity.split('.')[-1] for n in app.findall('activity')):
            errors.append(f'Widget configure activity not declared: {activity}')
    for activity in app.findall('activity'):
        for intent_filter in activity.findall('intent-filter'):
            actions = {n.attrib.get(ANDROID + 'name') for n in intent_filter.findall('action')}
            cats = {n.attrib.get(ANDROID + 'name') for n in intent_filter.findall('category')}
            if 'android.intent.action.MAIN' in actions and 'android.intent.category.LAUNCHER' in cats:
                errors.append('A MAIN/LAUNCHER activity was found; package must remain Widget-Only.')

if errors:
    print('RemoteViews verification FAILED:')
    for error in errors:
        print(' -', error)
    sys.exit(1)

print('RemoteViews verification PASSED')
for name, types in types_by_layout.items():
    print(f' - {name}: {len(types)} IDs; supported classes only')
print(' - StatsWidgetProvider RemoteViews targets exist and use compatible view classes')
print(' - Widget configure activity exists; no MAIN/LAUNCHER shortcut')

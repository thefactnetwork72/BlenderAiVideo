import bpy
import json
import math
import os
import random
import sys
from mathutils import Vector

args = sys.argv[sys.argv.index("--") + 1:]
plan_path, output_path = args[0], args[1]
with open(plan_path, "r", encoding="utf-8") as handle:
    plan = json.load(handle)
scenes = plan["scenes"]

bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
scene = bpy.context.scene
scene.render.engine = "BLENDER_EEVEE_NEXT" if "BLENDER_EEVEE_NEXT" in bpy.types.RenderSettings.bl_rna.properties["engine"].enum_items.keys() else "BLENDER_EEVEE"
scene.render.resolution_x = 720
scene.render.resolution_y = 1280
scene.render.resolution_percentage = 100
# Oracle Always Free A1 has two vCPUs; cap Blender threads to avoid oversubscription.
scene.render.threads_mode = "FIXED"
scene.render.threads = 2
scene.render.fps = 30
scene.frame_start = 1
scene.frame_end = 900
scene.render.image_settings.file_format = "FFMPEG"
scene.render.ffmpeg.format = "MPEG4"
scene.render.ffmpeg.codec = "H264"
scene.render.ffmpeg.constant_rate_factor = "MEDIUM"
scene.render.ffmpeg.ffmpeg_preset = "REALTIME"
scene.render.filepath = output_path
scene.render.film_transparent = False
scene.render.image_settings.color_mode = "RGB"
scene.view_settings.view_transform = "Standard"
scene.display.shading.light = "STUDIO"
if hasattr(scene, "eevee"):
    scene.eevee.taa_render_samples = 16

def material(name, color, roughness=0.8):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*color, 1.0)
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    if bsdf:
        bsdf.inputs["Base Color"].default_value = (*color, 1.0)
        bsdf.inputs["Roughness"].default_value = roughness
    return mat

skin = material("Warm skin", (0.68, 0.43, 0.29))
dark = material("Deep details", (0.07, 0.055, 0.05))
green = material("Forest green", (0.07, 0.25, 0.12))
wood = material("Warm wood", (0.28, 0.13, 0.06))
stone = material("Stone", (0.28, 0.31, 0.34))
water = material("Water", (0.035, 0.22, 0.36), 0.25)
gold = material("Golden accent", (0.82, 0.48, 0.10))
floor_mat = material("Ground", (0.22, 0.25, 0.18))
white = material("Cloth", (0.75, 0.70, 0.60))

def apply_mat(obj, mat):
    obj.data.materials.append(mat)
    return obj

def cube(name, location, scale, mat, bevel=0.0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = scale
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    apply_mat(obj, mat)
    if bevel:
        mod = obj.modifiers.new("Soft edges", "BEVEL")
        mod.width = bevel
        mod.segments = 3
    return obj

def sphere(name, location, scale, mat):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=12, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.scale = scale
    apply_mat(obj, mat)
    bpy.ops.object.shade_smooth()
    return obj

def cylinder(name, location, radius, depth, mat, rotation=None):
    bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=radius, depth=depth, location=location)
    obj = bpy.context.object
    obj.name = name
    if rotation:
        obj.rotation_euler = rotation
    apply_mat(obj, mat)
    return obj

def track(obj, frame, path="hide_render"):
    obj.keyframe_insert(data_path=path, frame=frame)

def visibility(obj, start, end):
    obj.hide_render = True
    track(obj, max(1, start - 1))
    obj.hide_render = False
    track(obj, start)
    obj.hide_render = True
    track(obj, min(900, end + 1))

def look_at(obj, point):
    obj.rotation_euler = (Vector(point) - obj.location).to_track_quat("-Z", "Y").to_euler()

# Camera and studio lighting.
bpy.ops.object.camera_add(location=(0, -10.8, 4.0))
camera = bpy.context.object
camera.name = "Vertical story camera"
camera.data.lens = 48
look_at(camera, (0, 0, 1.25))
scene.camera = camera
bpy.ops.object.light_add(type="AREA", location=(-4, -5, 7))
key = bpy.context.object
key.data.energy = 850
key.data.shape = "DISK"
key.data.size = 5
look_at(key, (0, 0, 1))
bpy.ops.object.light_add(type="AREA", location=(4, 1, 4))
fill = bpy.context.object
fill.data.energy = 500
fill.data.color = (0.55, 0.68, 1.0)
fill.data.size = 4
look_at(fill, (0, 0, 1))

# Persistent ground and a scene-specific automatically selected character.
ground = cube("Ground plane", (0, 0, -0.12), (30, 30, 0.2), floor_mat)

def add_scene_character(item, index, start_frame, end_frame):
    text = " ".join(item.get("characters", [])) + " " + item.get("dialogue_or_voiceover", "")
    text = text.lower()
    animal = any(word in text for word in ("animal", "dog", "cat", "horse", "lion", "कुत्ता", "बिल्ली", "घोड़ा", "शेर"))
    child = any(word in text for word in ("child", "boy", "girl", "बच्चा", "लड़का", "लड़की"))
    female = any(word in text for word in ("female", "woman", "girl", "queen", "रानी", "लड़की", "औरत"))
    palette = [(0.18, 0.30, 0.62), (0.48, 0.18, 0.12), (0.16, 0.42, 0.30), (0.48, 0.34, 0.12)]
    outfit = material("Scene %d auto outfit" % (index + 1), palette[index % len(palette)])
    skin_mat = material("Scene %d character skin" % (index + 1), (0.68, 0.43, 0.29))
    scale = 0.78 if child else 1.0
    parts = []
    if animal:
        parts.append(sphere("Scene %d animal body" % (index + 1), (0, 0, 0.65), (0.62, 0.28, 0.32), outfit))
        parts.append(sphere("Scene %d animal head" % (index + 1), (0.42, -0.02, 0.88), (0.28, 0.25, 0.25), skin_mat))
        for side in (-1, 1):
            parts.append(cylinder("Scene %d animal leg" % (index + 1), (side * 0.30, 0, 0.28), 0.075, 0.45, dark))
    else:
        parts.append(cube("Scene %d character torso" % (index + 1), (0, 0, 1.15 * scale), (0.58, 0.32, 0.78 * scale), outfit, 0.10))
        parts.append(sphere("Scene %d character head" % (index + 1), (0, 0, 1.82 * scale), (0.27, 0.25, 0.31), skin_mat))
        parts.append(sphere("Scene %d character hair" % (index + 1), (0, 0.02, 2.00 * scale), (0.28, 0.25, 0.18), dark))
        for side in (-1, 1):
            parts.append(cylinder("Scene %d character arm" % (index + 1), (side * 0.42, 0, 1.18 * scale), 0.085, 0.72 * scale, skin_mat))
            parts.append(cylinder("Scene %d character leg" % (index + 1), (side * 0.16, 0, 0.42 * scale), 0.11, 0.78 * scale, dark))
            parts.append(sphere("Scene %d character hand" % (index + 1), (side * 0.43, -0.01, 0.80 * scale), (0.10, 0.10, 0.11), skin_mat))
    for obj in parts:
        visibility(obj, start_frame, end_frame)

    action = item.get("action", "").lower()
    moving = any(word in action for word in ("run", "walk", "चल", "दौड़", "भाग"))
    talking = any(word in action for word in ("talk", "speak", "बोला", "बोली", "कहा"))
    for obj in parts:
        if "arm" in obj.name.lower():
            obj.rotation_euler.y = -0.5 if talking else (0.30 if moving else 0.08)
            obj.keyframe_insert(data_path="rotation_euler", frame=start_frame)
            obj.rotation_euler.y *= -1
            obj.keyframe_insert(data_path="rotation_euler", frame=end_frame)
        elif "leg" in obj.name.lower():
            obj.rotation_euler.x = 0.35 if moving else 0.0
            obj.keyframe_insert(data_path="rotation_euler", frame=start_frame)
            obj.rotation_euler.x *= -1
            obj.keyframe_insert(data_path="rotation_euler", frame=end_frame)

# Each scene receives its own generated environment and relevant props.
frame_cursor = 1
scene_spans = []
for index, item in enumerate(scenes):
    start = frame_cursor
    end = min(900, start + item["duration_seconds"] * 30 - 1)
    scene_spans.append((start, end, item))
    env = item.get("environment", "").lower()
    story = (item.get("dialogue_or_voiceover", "") + " " + item.get("action", "")).lower()
    add_scene_character(item, index, start, end)
    group = []

    if any(w in env for w in ("forest", "जंगल", "वन")) or any(w in story for w in ("forest", "tree", "पेड़", "जंगल")):
        for n in range(7):
            x = -4.0 + n * 1.3
            trunk = cylinder("Forest tree trunk", (x, 2.2, 1.0), 0.16, 2.0, wood)
            crown = sphere("Forest tree crown", (x, 2.2, 2.25), (0.75, 0.75, 0.95), green)
            group.extend([trunk, crown])
    elif any(w in env for w in ("water", "rain", "समुद्र", "नदी", "बारिश")):
        group.append(cube("Waterfront", (0, 3.0, 0.02), (16, 5, 0.08), water))
        for n in range(5):
            group.append(cube("Water ripple", (-3 + n * 1.5, 0.7, 0.08), (0.9, 0.035, 0.02), white))
    elif any(w in env for w in ("palace", "royal", "महल", "किला")):
        group.append(cube("Palace hall", (0, 3, 1.3), (7, 1, 2.6), gold, 0.12))
        for x in (-2.5, -1.25, 1.25, 2.5):
            group.append(cylinder("Palace pillar", (x, 2.2, 1.3), 0.22, 2.6, white))
    elif any(w in env for w in ("house", "home", "घर", "कमरा")):
        group.append(cube("House wall", (0, 3, 1.25), (5, 0.5, 2.5), white))
        group.append(cube("House roof", (0, 3, 2.8), (5.8, 0.8, 0.25), wood))
        group.append(cube("House door", (0, 2.72, 0.75), (0.8, 0.08, 1.5), wood))
    elif any(w in env for w in ("city", "street", "शहर", "सड़क", "बाजार")):
        for n in range(5):
            group.append(cube("City building", (-4 + n * 2, 3.2, 1.5), (1.4, 1.2, 3.0 + (n % 2)), stone, 0.08))
    elif any(w in env for w in ("mountain", "पहाड़", "बर्फ")):
        for n in range(4):
            group.append(sphere("Mountain", (-4 + n * 2.5, 4, 1.4), (1.8, 0.8, 2.2), white))
    else:
        group.append(sphere("Distant scenery", (0, 5, 1.0), (5, 0.3, 2.2), green))

    # Props are chosen from story/action keywords; they are actual scene objects.
    if any(w in story for w in ("lantern", "दीया", "लालटेन")):
        group.extend([cylinder("Lantern body", (0.9, -0.15, 1.0), 0.14, 0.35, gold),
                      sphere("Lantern glow", (0.9, -0.15, 1.0), (0.09, 0.09, 0.16), gold)])
    if any(w in story for w in ("car", "vehicle", "गाड़ी", "कार")):
        group.append(cube("Story car body", (1.4, 0.2, 0.55), (1.6, 0.65, 0.45), gold, 0.12))
        for x in (0.9, 1.9):
            group.append(cylinder("Car wheel", (x, -0.16, 0.25), 0.22, 0.12, dark, (math.pi / 2, 0, 0)))
    if any(w in story for w in ("book", "किताब", "पुस्तक")):
        group.append(cube("Story book", (0.8, -0.2, 0.9), (0.42, 0.12, 0.55), gold, 0.025))
    if any(w in story for w in ("sword", "तलवार")):
        group.append(cube("Story sword", (0.85, -0.1, 1.2), (0.08, 0.08, 1.0), stone))
    if any(w in story for w in ("umbrella", "छाता", "rain", "बारिश")):
        group.append(cylinder("Umbrella handle", (0.75, -0.1, 1.1), 0.035, 1.2, wood))
        group.append(sphere("Umbrella canopy", (0.75, -0.1, 1.72), (0.55, 0.12, 0.18), gold))
    for obj in group:
        visibility(obj, start, end)

    # Per-scene camera framing and lighting variation.
    camera.location = (0, -10.8, 4.0)
    if "close" in item.get("camera", "").lower() or "close-up" in item.get("camera", "").lower():
        camera.location = (0, -7.0, 3.1)
    elif "wide" in item.get("camera", "").lower():
        camera.location = (0, -13.0, 5.0)
    look_at(camera, (0, 0, 1.25))
    camera.keyframe_insert(data_path="location", frame=start)
    camera.keyframe_insert(data_path="rotation_euler", frame=start)
    camera.keyframe_insert(data_path="location", frame=end)
    camera.keyframe_insert(data_path="rotation_euler", frame=end)

    light_text = item.get("lighting", "").lower()
    key.data.color = (0.48, 0.58, 1.0) if any(w in light_text for w in ("moon", "night", "cool", "रात")) else (1.0, 0.78, 0.52)
    key.data.energy = 650 if any(w in light_text for w in ("night", "dark", "रात")) else 950
    key.data.keyframe_insert(data_path="color", frame=start)
    key.data.keyframe_insert(data_path="energy", frame=start)
    frame_cursor = end + 1

# Scene-specific character motion is keyed while each scene's character is visible.

# Smooth interpolation for camera and character keyframes.
for obj in bpy.data.objects:
    if obj.animation_data and obj.animation_data.action:
        for curve in obj.animation_data.action.fcurves:
            for keyframe in curve.keyframe_points:
                keyframe.interpolation = "BEZIER"

scene.frame_set(1)
scene.render.filepath = output_path
print("BLENDERAIVIDEO_RENDER_BEGIN", flush=True)
bpy.ops.render.render(animation=True)
print("BLENDERAIVIDEO_RENDER_COMPLETE", flush=True)

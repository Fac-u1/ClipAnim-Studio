use crate::model::{FilterType, TimelineClip, TrackType, TransitionType};
use crate::theme::{ACCENT_CYAN, ACCENT_EMERALD, ACCENT_GOLD, ACCENT_MAGENTA, ACCENT_VIOLET, BG_OBSIDIAN, BORDER_SUBTLE, TEXT_MUTED, TEXT_PRIMARY};
use clipanim_core::{build_mesh, interpolate_transform, transform_point, Shape3D, Transform3D, Vec3};
use eframe::egui::{self, Align2, Color32, CornerRadius, FontId, Pos2, Rect, Sense, Shape, Stroke, StrokeKind};

pub struct CameraOrbit {
    pub yaw_deg: f32,
    pub pitch_deg: f32,
    pub distance: f32,
}

impl Default for CameraOrbit {
    fn default() -> Self {
        Self {
            yaw_deg: 22.0,
            pitch_deg: 16.0,
            distance: 4.2,
        }
    }
}

fn project_point(
    world: Vec3,
    cam: &CameraOrbit,
    center: Pos2,
    focal: f32,
) -> Option<(Pos2, f32)> {
    let (sy, cy) = cam.yaw_deg.to_radians().sin_cos();
    let (sp, cp) = cam.pitch_deg.to_radians().sin_cos();

    // Rotate by camera yaw then pitch
    let x1 = world.x * cy + world.z * sy;
    let z1 = -world.x * sy + world.z * cy;
    let y2 = world.y * cp - z1 * sp;
    let z2 = world.y * sp + z1 * cp;

    let z_cam = cam.distance - z2;
    if z_cam < 0.35 {
        return None;
    }
    let sx = center.x + (x1 * focal) / z_cam;
    let sy_screen = center.y - (y2 * focal) / z_cam;
    Some((Pos2::new(sx, sy_screen), z_cam))
}

pub fn render_viewport(
    ui: &mut egui::Ui,
    clips: &[TimelineClip],
    playhead_sec: f32,
    aspect_ratio: &str,
    cam: &mut CameraOrbit,
) {
    let avail = ui.available_size();
    let (resp, painter) = ui.allocate_painter(avail, Sense::click_and_drag());
    let outer = resp.rect;

    painter.rect_filled(outer, CornerRadius::same(14), Color32::from_rgb(8, 10, 15));
    painter.rect_stroke(outer, CornerRadius::same(14), Stroke::new(1.0, BORDER_SUBTLE), StrokeKind::Inside);

    if resp.dragged() {
        let delta = resp.drag_delta();
        cam.yaw_deg = (cam.yaw_deg + delta.x * 0.55) % 360.0;
        cam.pitch_deg = (cam.pitch_deg + delta.y * 0.45).clamp(-75.0, 75.0);
    }
    if resp.hovered() {
        let scroll = ui.input(|i| i.smooth_scroll_delta.y);
        if scroll.abs() > 0.1 {
            cam.distance = (cam.distance - scroll * 0.008).clamp(2.2, 9.0);
        }
    }

    // Compute cinema frame inside outer rect
    let ratio = if aspect_ratio == "9:16" { 9.0 / 16.0 } else { 16.0 / 9.0 };
    let pad = 20.0;
    let max_w = (outer.width() - pad * 2.0).max(160.0);
    let max_h = (outer.height() - pad * 2.0).max(120.0);
    let (frame_w, frame_h) = if max_w / max_h > ratio {
        (max_h * ratio, max_h)
    } else {
        (max_w, max_w / ratio)
    };
    let stage = Rect::from_center_size(outer.center(), egui::vec2(frame_w, frame_h));

    // Active clips at playhead
    let active: Vec<&TimelineClip> = clips
        .iter()
        .filter(|c| playhead_sec >= c.start_sec && playhead_sec <= c.end_sec())
        .collect();

    let dominant_filter = active
        .iter()
        .rev()
        .find(|c| c.filter != FilterType::None)
        .map(|c| c.filter)
        .unwrap_or(FilterType::None);

    let stage_bg = match dominant_filter {
        FilterType::Cyberpunk => Color32::from_rgb(13, 12, 32),
        FilterType::AnimeCel => Color32::from_rgb(18, 22, 36),
        FilterType::Vintage => Color32::from_rgb(26, 21, 16),
        FilterType::Cinema => Color32::from_rgb(10, 14, 24),
        FilterType::None => Color32::from_rgb(14, 18, 28),
    };
    painter.rect_filled(stage, CornerRadius::same(10), stage_bg);
    painter.rect_stroke(stage, CornerRadius::same(10), Stroke::new(1.5, ACCENT_VIOLET.gamma_multiply(0.55)), StrokeKind::Inside);

    let clipped = painter.with_clip_rect(stage.shrink(2.0));
    let center = stage.center();
    let focal = stage.height().min(stage.width()) * 0.88;

    // Subtle radial-feel glow backdrop
    clipped.circle_filled(center, stage.height() * 0.34, ACCENT_VIOLET.gamma_multiply(0.08));
    clipped.circle_filled(
        Pos2::new(center.x + stage.width() * 0.14, center.y - stage.height() * 0.12),
        stage.height() * 0.22,
        ACCENT_CYAN.gamma_multiply(0.06),
    );

    // Draw Blender-style 3D floor grid
    let grid_y = -0.85;
    let grid_stroke = Stroke::new(1.0, Color32::from_rgba_unmultiplied(120, 140, 185, 42));
    for i in -4..=4 {
        let f = i as f32 * 0.65;
        if let (Some((a, _)), Some((b, _))) = (
            project_point(Vec3::new(f, grid_y, -2.6), cam, center, focal),
            project_point(Vec3::new(f, grid_y, 2.6), cam, center, focal),
        ) {
            clipped.line_segment([a, b], grid_stroke);
        }
        if let (Some((a, _)), Some((b, _))) = (
            project_point(Vec3::new(-2.6, grid_y, f), cam, center, focal),
            project_point(Vec3::new(2.6, grid_y, f), cam, center, focal),
        ) {
            clipped.line_segment([a, b], grid_stroke);
        }
    }
    // X and Z origin axes
    if let (Some((a, _)), Some((b, _))) = (
        project_point(Vec3::new(-2.6, grid_y, 0.0), cam, center, focal),
        project_point(Vec3::new(2.6, grid_y, 0.0), cam, center, focal),
    ) {
        clipped.line_segment([a, b], Stroke::new(1.4, ACCENT_MAGENTA.gamma_multiply(0.55)));
    }
    if let (Some((a, _)), Some((b, _))) = (
        project_point(Vec3::new(0.0, grid_y, -2.6), cam, center, focal),
        project_point(Vec3::new(0.0, grid_y, 2.6), cam, center, focal),
    ) {
        clipped.line_segment([a, b], Stroke::new(1.4, ACCENT_CYAN.gamma_multiply(0.55)));
    }

    // Collect & render 3D triangles from active Scene3D clips
    struct TriDraw {
        pts: Vec<Pos2>,
        depth: f32,
        fill: Color32,
        edge: Color32,
    }
    let mut tris: Vec<TriDraw> = Vec::new();
    let light_dir = Vec3::new(0.45, 0.80, 0.40).normalized();

    for clip in active.iter().filter(|c| c.track == TrackType::Scene3D && c.shape != Shape3D::None) {
        let local_t = ((playhead_sec - clip.start_sec) / clip.duration_sec.max(0.05)).clamp(0.0, 1.0);
        let mut transform = interpolate_transform(clip.start_t, clip.end_t, local_t);

        let alpha_mul = match clip.transition {
            TransitionType::Fade if local_t < 0.15 => (local_t / 0.15).clamp(0.05, 1.0),
            TransitionType::Zoom if local_t < 0.25 => {
                transform.scale *= 0.6 + 0.4 * (local_t / 0.25);
                1.0
            }
            TransitionType::Slide if local_t < 0.25 => {
                transform.x -= (1.0 - local_t / 0.25) * 1.4;
                1.0
            }
            _ => 1.0,
        };

        let mesh = build_mesh(clip.shape);
        let world_verts: Vec<Vec3> = mesh
            .vertices
            .iter()
            .map(|&v| transform_point(v, transform))
            .collect();

        let base_c = clip.color32();
        for [ia, ib, ic] in mesh.faces {
            let va = world_verts[ia];
            let vb = world_verts[ib];
            let vc = world_verts[ic];

            let normal = vb.sub(va).cross(vc.sub(va)).normalized();
            let diffuse = normal.dot(light_dir).max(0.0);
            let ambient = 0.34;
            let shade = (ambient + diffuse * 0.66).clamp(0.25, 1.12);

            let (pa, za) = match project_point(va, cam, center, focal) {
                Some(v) => v,
                None => continue,
            };
            let (pb, zb) = match project_point(vb, cam, center, focal) {
                Some(v) => v,
                None => continue,
            };
            let (pc, zc) = match project_point(vc, cam, center, focal) {
                Some(v) => v,
                None => continue,
            };

            let r = ((base_c.r() as f32) * shade).min(255.0) as u8;
            let g = ((base_c.g() as f32) * shade).min(255.0) as u8;
            let b = ((base_c.b() as f32) * shade).min(255.0) as u8;
            let a = (242.0 * alpha_mul) as u8;

            let edge_color = match clip.filter {
                FilterType::AnimeCel => Color32::from_rgba_unmultiplied(15, 18, 28, a),
                FilterType::Cyberpunk => Color32::from_rgba_unmultiplied(0, 235, 240, (140.0 * alpha_mul) as u8),
                _ => Color32::from_rgba_unmultiplied(255, 255, 255, (38.0 * alpha_mul) as u8),
            };

            tris.push(TriDraw {
                pts: vec![pa, pb, pc],
                depth: (za + zb + zc) / 3.0,
                fill: Color32::from_rgba_unmultiplied(r, g, b, a),
                edge: edge_color,
            });
        }
    }

    tris.sort_by(|a, b| b.depth.partial_cmp(&a.depth).unwrap_or(std::cmp::Ordering::Equal));
    for tri in tris {
        clipped.add(Shape::convex_polygon(
            tri.pts,
            tri.fill,
            Stroke::new(0.9, tri.edge),
        ));
    }

    // Active Video / Media card overlay if present
    for media_clip in active.iter().filter(|c| c.track == TrackType::VideoImage) {
        let badge_rect = Rect::from_min_size(
            Pos2::new(stage.left() + 14.0, stage.top() + 44.0),
            egui::vec2(210.0, 28.0),
        );
        clipped.rect_filled(badge_rect, CornerRadius::same(8), BG_OBSIDIAN.gamma_multiply(0.8));
        clipped.text(
            badge_rect.center(),
            Align2::CENTER_CENTER,
            format!("Media: {}", media_clip.title),
            FontId::proportional(12.5),
            ACCENT_CYAN,
        );
    }

    // Active Text overlays inside frame
    let mut text_y = stage.bottom() - 42.0;
    for txt in active.iter().filter(|c| c.track == TrackType::Text && !c.text_overlay.trim().is_empty()) {
        let pill_w = (stage.width() * 0.82).min(480.0);
        let pill = Rect::from_center_size(Pos2::new(center.x, text_y), egui::vec2(pill_w, 38.0));
        clipped.rect_filled(pill, CornerRadius::same(10), Color32::from_rgba_unmultiplied(10, 12, 18, 195));
        clipped.rect_stroke(pill, CornerRadius::same(10), Stroke::new(1.0, txt.color32().gamma_multiply(0.75)), StrokeKind::Inside);
        clipped.text(
            pill.center(),
            Align2::CENTER_CENTER,
            &txt.text_overlay,
            FontId::proportional(17.0),
            txt.color32(),
        );
        text_y -= 44.0;
    }

    // Top HUD chips inside stage
    let hud_rect = Rect::from_min_size(Pos2::new(stage.left() + 12.0, stage.top() + 10.0), egui::vec2(175.0, 24.0));
    clipped.rect_filled(hud_rect, CornerRadius::same(6), Color32::from_rgba_unmultiplied(11, 14, 20, 200));
    clipped.text(
        hud_rect.center(),
        Align2::CENTER_CENTER,
        format!("Vista 3D • {} • {:.1}s", aspect_ratio, playhead_sec),
        FontId::monospace(11.5),
        ACCENT_GOLD,
    );

    // Bottom-right hint for camera orbit
    clipped.text(
        Pos2::new(stage.right() - 12.0, stage.bottom() - 12.0),
        Align2::RIGHT_BOTTOM,
        "Arrastrá para rotar cámara 3D • Rueda: zoom",
        FontId::proportional(11.5),
        TEXT_MUTED.gamma_multiply(0.85),
    );

    // Audio active indicator
    if active.iter().any(|c| c.track == TrackType::Audio) {
        let aud = Rect::from_min_size(Pos2::new(stage.right() - 110.0, stage.top() + 10.0), egui::vec2(98.0, 24.0));
        clipped.rect_filled(aud, CornerRadius::same(6), Color32::from_rgba_unmultiplied(11, 14, 20, 200));
        clipped.text(
            aud.center(),
            Align2::CENTER_CENTER,
            "Audio activo",
            FontId::proportional(11.5),
            ACCENT_EMERALD,
        );
    }

    let _ = TEXT_PRIMARY;
}

pub fn render_frame_pixels(
    width: usize,
    height: usize,
    clips: &[TimelineClip],
    playhead_sec: f32,
    cam: &CameraOrbit,
) -> Vec<[u8; 3]> {
    let mut buf = vec![[14u8, 18, 28]; width * height];
    let center = Pos2::new(width as f32 * 0.5, height as f32 * 0.5);
    let focal = (width.min(height) as f32) * 0.88;
    let light_dir = Vec3::new(0.45, 0.80, 0.40).normalized();

    let mut tris: Vec<([Pos2; 3], f32, [u8; 3])> = Vec::new();
    for clip in clips
        .iter()
        .filter(|c| c.track == TrackType::Scene3D && c.shape != Shape3D::None && playhead_sec >= c.start_sec && playhead_sec <= c.end_sec())
    {
        let local_t = ((playhead_sec - clip.start_sec) / clip.duration_sec.max(0.05)).clamp(0.0, 1.0);
        let transform = interpolate_transform(clip.start_t, clip.end_t, local_t);
        let mesh = build_mesh(clip.shape);
        let world_verts: Vec<Vec3> = mesh.vertices.iter().map(|&v| transform_point(v, transform)).collect();
        for [ia, ib, ic] in mesh.faces {
            let va = world_verts[ia];
            let vb = world_verts[ib];
            let vc = world_verts[ic];
            let normal = vb.sub(va).cross(vc.sub(va)).normalized();
            let shade = (0.34 + normal.dot(light_dir).max(0.0) * 0.66).clamp(0.25, 1.1);
            if let (Some((pa, za)), Some((pb, zb)), Some((pc, zc))) = (
                project_point(va, cam, center, focal),
                project_point(vb, cam, center, focal),
                project_point(vc, cam, center, focal),
            ) {
                let col = [
                    ((clip.color[0] as f32) * shade).min(255.0) as u8,
                    ((clip.color[1] as f32) * shade).min(255.0) as u8,
                    ((clip.color[2] as f32) * shade).min(255.0) as u8,
                ];
                tris.push(([pa, pb, pc], (za + zb + zc) / 3.0, col));
            }
        }
    }
    tris.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));

    for ([a, b, c], _, col) in tris {
        let min_x = (a.x.min(b.x).min(c.x).floor() as isize).clamp(0, width as isize - 1) as usize;
        let max_x = (a.x.max(b.x).max(c.x).ceil() as isize).clamp(0, width as isize - 1) as usize;
        let min_y = (a.y.min(b.y).min(c.y).floor() as isize).clamp(0, height as isize - 1) as usize;
        let max_y = (a.y.max(b.y).max(c.y).ceil() as isize).clamp(0, height as isize - 1) as usize;
        if min_x >= max_x || min_y >= max_y {
            continue;
        }
        let area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
        if area.abs() < 0.001 {
            continue;
        }
        for py in min_y..=max_y {
            for px in min_x..=max_x {
                let p = Pos2::new(px as f32 + 0.5, py as f32 + 0.5);
                let w0 = ((b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)) / area;
                let w1 = ((c.x - b.x) * (p.y - b.y) - (c.y - b.y) * (p.x - b.x)) / area;
                let w2 = ((a.x - c.x) * (p.y - c.y) - (a.y - c.y) * (p.x - c.x)) / area;
                if w0 >= 0.0 && w1 >= 0.0 && w2 >= 0.0 {
                    buf[py * width + px] = col;
                }
            }
        }
    }
    buf
}

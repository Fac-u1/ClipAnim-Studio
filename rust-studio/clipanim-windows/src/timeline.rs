use crate::model::{TimelineClip, TrackType};
use crate::theme::{
    cyan_button, primary_button, subtle_button, ACCENT_CYAN, ACCENT_GOLD, BG_CARD, BG_OBSIDIAN,
    BG_SLATE, BORDER_SUBTLE, TEXT_MUTED, TEXT_PRIMARY,
};
use eframe::egui::{self, Align2, Color32, CornerRadius, FontId, Pos2, Rect, Sense, Stroke, StrokeKind};

pub enum TimelineAction {
    None,
    SplitSelected,
    DuplicateSelected,
    DeleteSelected,
}

pub fn render_timeline(
    ui: &mut egui::Ui,
    clips: &mut [TimelineClip],
    selected_clip_id: &mut Option<u64>,
    playhead_sec: &mut f32,
    is_playing: &mut bool,
    total_duration_sec: f32,
    px_per_sec: &mut f32,
) -> TimelineAction {
    let mut action = TimelineAction::None;

    // Transport & editing toolbar
    ui.horizontal(|ui| {
        let play_btn = if *is_playing {
            cyan_button("Pausar")
        } else {
            primary_button("Reproducir")
        };
        if ui.add(play_btn).clicked() {
            *is_playing = !*is_playing;
        }
        if ui.add(subtle_button("|< Inicio")).clicked() {
            *playhead_sec = 0.0;
            *is_playing = false;
        }
        ui.separator();
        let has_sel = selected_clip_id.is_some();
        if ui
            .add_enabled(has_sel, subtle_button("Dividir"))
            .clicked()
        {
            action = TimelineAction::SplitSelected;
        }
        if ui
            .add_enabled(has_sel, subtle_button("Duplicar"))
            .clicked()
        {
            action = TimelineAction::DuplicateSelected;
        }
        if ui
            .add_enabled(has_sel, subtle_button("Eliminar"))
            .clicked()
        {
            action = TimelineAction::DeleteSelected;
        }

        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
            ui.add(egui::Slider::new(px_per_sec, 42.0..=140.0).show_value(false));
            ui.label(egui::RichText::new("Zoom").color(TEXT_MUTED).small());
            ui.separator();
            ui.label(
                egui::RichText::new(format!("{:.2}s / {:.1}s", *playhead_sec, total_duration_sec))
                    .monospace()
                    .color(ACCENT_CYAN),
            );
        });
    });

    ui.add_space(6.0);

    // Multi-track timeline grid
    let label_col_w = 132.0;
    let ruler_h = 26.0;
    let track_h = 40.0;
    let total_h = ruler_h + track_h * 4.0 + 10.0;

    egui::ScrollArea::horizontal()
        .id_salt("timeline_hscroll")
        .show(ui, |ui| {
            let content_w = (label_col_w + total_duration_sec * *px_per_sec + 80.0)
                .max(ui.available_width());
            let (resp, painter) = ui.allocate_painter(
                egui::vec2(content_w, total_h),
                Sense::click_and_drag(),
            );
            let rect = resp.rect;

            painter.rect_filled(rect, CornerRadius::same(10), BG_OBSIDIAN);
            painter.rect_stroke(
                rect,
                CornerRadius::same(10),
                Stroke::new(1.0, BORDER_SUBTLE),
                StrokeKind::Inside,
            );

            let track_x0 = rect.left() + label_col_w;

            // Ruler background
            let ruler_rect = Rect::from_min_max(
                Pos2::new(track_x0, rect.top()),
                Pos2::new(rect.right(), rect.top() + ruler_h),
            );
            painter.rect_filled(ruler_rect, CornerRadius::ZERO, BG_SLATE);

            // Second ticks
            let max_sec = total_duration_sec.ceil() as i32 + 1;
            for sec in 0..=max_sec {
                let x = track_x0 + sec as f32 * *px_per_sec;
                if x > rect.right() {
                    break;
                }
                painter.line_segment(
                    [Pos2::new(x, rect.top() + 14.0), Pos2::new(x, rect.top() + ruler_h)],
                    Stroke::new(1.0, BORDER_SUBTLE),
                );
                painter.text(
                    Pos2::new(x + 4.0, rect.top() + 4.0),
                    Align2::LEFT_TOP,
                    format!("{sec}s"),
                    FontId::monospace(11.0),
                    TEXT_MUTED,
                );
            }

            // Track lanes
            for (idx, track) in TrackType::ALL.iter().enumerate() {
                let y0 = rect.top() + ruler_h + idx as f32 * track_h;
                let lane_rect = Rect::from_min_max(
                    Pos2::new(rect.left(), y0),
                    Pos2::new(rect.right(), y0 + track_h),
                );
                let lane_fill = if idx % 2 == 0 {
                    Color32::from_rgb(14, 18, 26)
                } else {
                    Color32::from_rgb(17, 21, 31)
                };
                painter.rect_filled(lane_rect, CornerRadius::ZERO, lane_fill);
                painter.line_segment(
                    [Pos2::new(rect.left(), y0), Pos2::new(rect.right(), y0)],
                    Stroke::new(1.0, BORDER_SUBTLE.gamma_multiply(0.5)),
                );

                // Track header on the left
                let header_rect = Rect::from_min_max(
                    Pos2::new(rect.left() + 4.0, y0 + 4.0),
                    Pos2::new(track_x0 - 6.0, y0 + track_h - 4.0),
                );
                painter.rect_filled(header_rect, CornerRadius::same(7), BG_CARD);
                painter.rect_filled(
                    Rect::from_min_size(header_rect.min, egui::vec2(4.0, header_rect.height())),
                    CornerRadius::same(2),
                    track.accent(),
                );
                painter.text(
                    Pos2::new(header_rect.left() + 12.0, header_rect.center().y),
                    Align2::LEFT_CENTER,
                    track.label(),
                    FontId::proportional(12.5),
                    TEXT_PRIMARY,
                );
            }

            // Interaction: check clip clicks & drags vs ruler scrub
            let pointer_pos = resp.interact_pointer_pos();
            let mut hit_clip_id: Option<u64> = None;
            if let Some(pos) = pointer_pos {
                for clip in clips.iter() {
                    let lane_idx = TrackType::ALL
                        .iter()
                        .position(|t| *t == clip.track)
                        .unwrap_or(0);
                    let y0 = rect.top() + ruler_h + lane_idx as f32 * track_h + 4.0;
                    let x0 = track_x0 + clip.start_sec * *px_per_sec;
                    let w = (clip.duration_sec * *px_per_sec).max(26.0);
                    let clip_rect = Rect::from_min_size(Pos2::new(x0, y0), egui::vec2(w, track_h - 8.0));
                    if clip_rect.contains(pos) {
                        hit_clip_id = Some(clip.id);
                    }
                }
            }

            if resp.drag_started() {
                if let Some(cid) = hit_clip_id {
                    *selected_clip_id = Some(cid);
                }
            }
            if resp.clicked() {
                if let Some(cid) = hit_clip_id {
                    *selected_clip_id = Some(cid);
                } else if let Some(pos) = pointer_pos {
                    if pos.x >= track_x0 {
                        *playhead_sec = ((pos.x - track_x0) / *px_per_sec).clamp(0.0, total_duration_sec);
                    }
                }
            } else if resp.dragged() {
                if let Some(pos) = pointer_pos {
                    if pos.y <= rect.top() + ruler_h + 6.0 && pos.x >= track_x0 {
                        *playhead_sec = ((pos.x - track_x0) / *px_per_sec).clamp(0.0, total_duration_sec);
                    } else if let Some(cid) = hit_clip_id.or(*selected_clip_id) {
                        let dx_sec = resp.drag_delta().x / *px_per_sec;
                        if let Some(c) = clips.iter_mut().find(|c| c.id == cid) {
                            c.start_sec = (c.start_sec + dx_sec).clamp(0.0, (total_duration_sec - 0.5).max(0.0));
                        }
                    }
                }
            }

            // Paint clip blocks
            for clip in clips.iter() {
                let lane_idx = TrackType::ALL
                    .iter()
                    .position(|t| *t == clip.track)
                    .unwrap_or(0);
                let y0 = rect.top() + ruler_h + lane_idx as f32 * track_h + 4.0;
                let x0 = track_x0 + clip.start_sec * *px_per_sec;
                let w = (clip.duration_sec * *px_per_sec).max(26.0);
                let clip_rect = Rect::from_min_size(Pos2::new(x0, y0), egui::vec2(w, track_h - 8.0));

                let selected = *selected_clip_id == Some(clip.id);
                let c32 = clip.color32();
                painter.rect_filled(clip_rect, CornerRadius::same(7), c32.gamma_multiply(0.28));
                painter.rect_stroke(
                    clip_rect,
                    CornerRadius::same(7),
                    if selected {
                        Stroke::new(2.0, Color32::WHITE)
                    } else {
                        Stroke::new(1.0, c32.gamma_multiply(0.85))
                    },
                    StrokeKind::Inside,
                );

                // Clip title
                let clipped = painter.with_clip_rect(clip_rect.shrink(4.0));
                clipped.text(
                    Pos2::new(clip_rect.left() + 8.0, clip_rect.center().y),
                    Align2::LEFT_CENTER,
                    &clip.title,
                    FontId::proportional(12.5),
                    TEXT_PRIMARY,
                );

                // Keyframe diamonds on 3D clips
                if clip.track == TrackType::Scene3D {
                    let y_mid = clip_rect.center().y;
                    for kx in [clip_rect.left() + 6.0, clip_rect.right() - 6.0] {
                        let pts = vec![
                            Pos2::new(kx, y_mid - 4.0),
                            Pos2::new(kx + 4.0, y_mid),
                            Pos2::new(kx, y_mid + 4.0),
                            Pos2::new(kx - 4.0, y_mid),
                        ];
                        painter.add(egui::Shape::convex_polygon(pts, ACCENT_GOLD, Stroke::NONE));
                    }
                }
            }

            // Playhead needle
            let px = track_x0 + *playhead_sec * *px_per_sec;
            painter.line_segment(
                [Pos2::new(px, rect.top()), Pos2::new(px, rect.bottom())],
                Stroke::new(2.2, ACCENT_CYAN),
            );
            let head_pts = vec![
                Pos2::new(px - 6.0, rect.top() + 2.0),
                Pos2::new(px + 6.0, rect.top() + 2.0),
                Pos2::new(px, rect.top() + 12.0),
            ];
            painter.add(egui::Shape::convex_polygon(head_pts, ACCENT_CYAN, Stroke::NONE));
        });

    action
}

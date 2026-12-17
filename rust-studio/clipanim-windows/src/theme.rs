use eframe::egui::{self, Color32, CornerRadius, FontData, FontDefinitions, FontFamily, FontId, Margin, Stroke, TextStyle};
use std::sync::Arc;

pub const BG_OBSIDIAN: Color32 = Color32::from_rgb(11, 14, 20);
pub const BG_SLATE: Color32 = Color32::from_rgb(19, 24, 35);
pub const BG_CARD: Color32 = Color32::from_rgb(27, 34, 50);
pub const BG_ELEVATED: Color32 = Color32::from_rgb(36, 45, 66);
pub const BORDER_SUBTLE: Color32 = Color32::from_rgb(52, 64, 92);

pub const ACCENT_VIOLET: Color32 = Color32::from_rgb(124, 92, 255);
pub const ACCENT_CYAN: Color32 = Color32::from_rgb(0, 210, 211);
pub const ACCENT_GOLD: Color32 = Color32::from_rgb(254, 202, 87);
pub const ACCENT_EMERALD: Color32 = Color32::from_rgb(29, 209, 161);
pub const ACCENT_MAGENTA: Color32 = Color32::from_rgb(255, 107, 157);
pub const ACCENT_DANGER: Color32 = Color32::from_rgb(255, 94, 108);

pub const TEXT_PRIMARY: Color32 = Color32::from_rgb(241, 245, 255);
pub const TEXT_MUTED: Color32 = Color32::from_rgb(156, 168, 198);

pub fn apply_studio_theme(ctx: &egui::Context) {
    let mut fonts = FontDefinitions::default();
    fonts.font_data.insert(
        "plus_jakarta".to_owned(),
        Arc::new(FontData::from_static(include_bytes!(
            "../../../app/src/main/res/font/plus_jakarta_sans.ttf"
        ))),
    );
    fonts.font_data.insert(
        "jetbrains_mono".to_owned(),
        Arc::new(FontData::from_static(include_bytes!(
            "../../../app/src/main/res/font/jetbrains_mono.ttf"
        ))),
    );
    fonts
        .families
        .entry(FontFamily::Proportional)
        .or_default()
        .insert(0, "plus_jakarta".to_owned());
    fonts
        .families
        .entry(FontFamily::Monospace)
        .or_default()
        .insert(0, "jetbrains_mono".to_owned());
    ctx.set_fonts(fonts);

    let mut style = (*ctx.style()).clone();
    style.text_styles = [
        (TextStyle::Heading, FontId::new(21.0, FontFamily::Proportional)),
        (TextStyle::Body, FontId::new(14.5, FontFamily::Proportional)),
        (TextStyle::Button, FontId::new(14.0, FontFamily::Proportional)),
        (TextStyle::Monospace, FontId::new(13.0, FontFamily::Monospace)),
        (TextStyle::Small, FontId::new(12.0, FontFamily::Proportional)),
    ]
    .into();

    style.spacing.item_spacing = egui::vec2(10.0, 9.0);
    style.spacing.button_padding = egui::vec2(14.0, 8.0);
    style.spacing.interact_size = egui::vec2(40.0, 32.0);
    style.spacing.slider_width = 160.0;

    let mut visuals = egui::Visuals::dark();
    visuals.dark_mode = true;
    visuals.panel_fill = BG_SLATE;
    visuals.window_fill = BG_SLATE;
    visuals.extreme_bg_color = BG_OBSIDIAN;
    visuals.faint_bg_color = BG_CARD;
    visuals.override_text_color = Some(TEXT_PRIMARY);
    visuals.selection.bg_fill = ACCENT_VIOLET;
    visuals.selection.stroke = Stroke::new(1.5, Color32::WHITE);
    visuals.window_corner_radius = CornerRadius::same(14);
    visuals.window_stroke = Stroke::new(1.0, BORDER_SUBTLE);

    visuals.widgets.noninteractive.bg_fill = BG_CARD;
    visuals.widgets.noninteractive.weak_bg_fill = BG_CARD;
    visuals.widgets.noninteractive.bg_stroke = Stroke::new(1.0, BORDER_SUBTLE);
    visuals.widgets.noninteractive.corner_radius = CornerRadius::same(8);
    visuals.widgets.noninteractive.fg_stroke = Stroke::new(1.0, TEXT_PRIMARY);

    visuals.widgets.inactive.bg_fill = BG_ELEVATED;
    visuals.widgets.inactive.weak_bg_fill = BG_CARD;
    visuals.widgets.inactive.bg_stroke = Stroke::new(1.0, BORDER_SUBTLE);
    visuals.widgets.inactive.corner_radius = CornerRadius::same(9);
    visuals.widgets.inactive.fg_stroke = Stroke::new(1.0, TEXT_PRIMARY);

    visuals.widgets.hovered.bg_fill = Color32::from_rgb(52, 65, 96);
    visuals.widgets.hovered.weak_bg_fill = BG_ELEVATED;
    visuals.widgets.hovered.bg_stroke = Stroke::new(1.2, ACCENT_CYAN);
    visuals.widgets.hovered.corner_radius = CornerRadius::same(9);
    visuals.widgets.hovered.fg_stroke = Stroke::new(1.5, Color32::WHITE);

    visuals.widgets.active.bg_fill = ACCENT_VIOLET;
    visuals.widgets.active.weak_bg_fill = ACCENT_VIOLET;
    visuals.widgets.active.bg_stroke = Stroke::new(1.5, ACCENT_CYAN);
    visuals.widgets.active.corner_radius = CornerRadius::same(9);
    visuals.widgets.active.fg_stroke = Stroke::new(1.5, Color32::WHITE);

    style.visuals = visuals;
    ctx.set_style(style);
}

pub fn card_frame() -> egui::Frame {
    egui::Frame::new()
        .fill(BG_CARD)
        .stroke(Stroke::new(1.0, BORDER_SUBTLE))
        .corner_radius(CornerRadius::same(12))
        .inner_margin(Margin::same(14))
}

pub fn primary_button(label: &str) -> egui::Button<'_> {
    egui::Button::new(egui::RichText::new(label).color(Color32::WHITE).strong())
        .fill(ACCENT_VIOLET)
        .corner_radius(CornerRadius::same(9))
}

pub fn cyan_button(label: &str) -> egui::Button<'_> {
    egui::Button::new(egui::RichText::new(label).color(BG_OBSIDIAN).strong())
        .fill(ACCENT_CYAN)
        .corner_radius(CornerRadius::same(9))
}

pub fn subtle_button(label: &str) -> egui::Button<'_> {
    egui::Button::new(egui::RichText::new(label).color(TEXT_PRIMARY))
        .fill(BG_ELEVATED)
        .stroke(Stroke::new(1.0, BORDER_SUBTLE))
        .corner_radius(CornerRadius::same(9))
}

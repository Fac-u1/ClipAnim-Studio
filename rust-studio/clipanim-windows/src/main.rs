mod model;
mod theme;
mod timeline;
mod viewport_3d;

use clipanim_core::{
    generate_bmp_bytes, generate_shape_gltf, generate_shape_obj, generate_wav_bytes,
    interpolate_transform, Shape3D, Transform3D,
};
use eframe::egui::{self, Color32, CornerRadius, RichText, Stroke};
use model::{
    build_template_clips, generate_ai_scene_from_prompt, DockTab, ExportFormat, FilterType,
    TimelineClip, TrackType, TransitionType,
};
use std::fs;
use std::path::PathBuf;
use theme::{
    apply_studio_theme, card_frame, cyan_button, primary_button, subtle_button, ACCENT_CYAN,
    ACCENT_EMERALD, ACCENT_GOLD, ACCENT_MAGENTA, ACCENT_VIOLET, BG_CARD, BG_OBSIDIAN, BG_SLATE,
    BORDER_SUBTLE, TEXT_MUTED, TEXT_PRIMARY,
};
use timeline::{render_timeline, TimelineAction};
use viewport_3d::{render_frame_pixels, render_viewport, CameraOrbit};

fn main() -> eframe::Result<()> {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1280.0, 800.0])
            .with_min_inner_size([960.0, 620.0]),
        ..Default::default()
    };
    eframe::run_native(
        "ClipAnim Studio — Editor de Video y 3D",
        options,
        Box::new(|cc| {
            apply_studio_theme(&cc.egui_ctx);
            Ok(Box::new(ClipAnimWindowsApp::default()))
        }),
    )
}

struct ClipAnimWindowsApp {
    authenticated: bool,
    has_saved_profile: bool,
    username: String,
    password: String,
    auth_error: String,

    project_title: String,
    aspect_ratio: String,
    playhead_sec: f32,
    is_playing: bool,
    px_per_sec: f32,
    camera: CameraOrbit,

    clips: Vec<TimelineClip>,
    selected_clip_id: Option<u64>,
    next_clip_id: u64,

    active_dock: DockTab,
    ai_prompt: String,
    import_path_input: String,
    show_export_modal: bool,
    export_format: ExportFormat,
    export_status: String,
}

fn portable_profile_path() -> PathBuf {
    std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|d| d.join("clipanim_profile.dat")))
        .unwrap_or_else(|| PathBuf::from("clipanim_profile.dat"))
}

fn export_directory() -> PathBuf {
    if let Ok(home) = std::env::var("USERPROFILE") {
        let dir = PathBuf::from(home).join("Downloads").join("ClipAnimStudio");
        if fs::create_dir_all(&dir).is_ok() {
            return dir;
        }
    }
    PathBuf::from(".")
}

fn hash_secret(user: &str, pass: &str) -> String {
    let mut acc: u64 = 0xcbf29ce484222325;
    for b in format!("{}:{}", user.trim().to_lowercase(), pass).as_bytes() {
        acc ^= *b as u64;
        acc = acc.wrapping_mul(0x100000001b3);
    }
    format!("{acc:016x}")
}

fn load_saved_profile() -> Option<(String, String)> {
    let content = fs::read_to_string(portable_profile_path()).ok()?;
    let mut lines = content.lines();
    let user = lines.next()?.trim().to_string();
    let hash = lines.next()?.trim().to_string();
    if user.is_empty() || hash.is_empty() {
        None
    } else {
        Some((user, hash))
    }
}

impl Default for ClipAnimWindowsApp {
    fn default() -> Self {
        let saved = load_saved_profile();
        let mut next_id = 100u64;
        let clips = build_template_clips("serie_3d", &mut next_id);
        let first_id = clips.first().map(|c| c.id);
        Self {
            authenticated: false,
            has_saved_profile: saved.is_some(),
            username: saved.map(|(u, _)| u).unwrap_or_default(),
            password: String::new(),
            auth_error: String::new(),
            project_title: "Mi Serie Animada 3D".to_string(),
            aspect_ratio: "16:9".to_string(),
            playhead_sec: 1.5,
            is_playing: false,
            px_per_sec: 76.0,
            camera: CameraOrbit::default(),
            clips,
            selected_clip_id: first_id,
            next_clip_id: next_id,
            active_dock: DockTab::Objects3D,
            ai_prompt: "Robot protagonista en ciudad cyberpunk".to_string(),
            import_path_input: String::new(),
            show_export_modal: false,
            export_format: ExportFormat::Obj3D,
            export_status: String::new(),
        }
    }
}

impl ClipAnimWindowsApp {
    fn total_duration_sec(&self) -> f32 {
        self.clips
            .iter()
            .map(|c| c.end_sec())
            .fold(10.0f32, f32::max)
            .clamp(6.0, 120.0)
    }

    fn try_login(&mut self) {
        let clean_user = self.username.trim().to_string();
        if clean_user.len() < 2 || self.password.len() < 4 {
            self.auth_error = "Ingresá un nombre (mín. 2 letras) y contraseña (mín. 4).".into();
            return;
        }
        if let Some((saved_user, saved_hash)) = load_saved_profile() {
            if saved_user.eq_ignore_ascii_case(&clean_user)
                && saved_hash == hash_secret(&clean_user, &self.password)
            {
                self.authenticated = true;
                self.auth_error.clear();
            } else {
                self.auth_error = "Nombre o contraseña incorrectos.".into();
            }
        } else {
            let hash = hash_secret(&clean_user, &self.password);
            let _ = fs::write(portable_profile_path(), format!("{clean_user}\n{hash}\n"));
            self.has_saved_profile = true;
            self.authenticated = true;
            self.auth_error.clear();
        }
    }

    fn add_shape_clip(&mut self, shape: Shape3D) {
        self.next_clip_id += 1;
        let id = self.next_clip_id;
        let color = match shape {
            Shape3D::Character => [124, 92, 255],
            Shape3D::Torus => [0, 210, 211],
            Shape3D::Cube => [255, 107, 157],
            Shape3D::Sphere => [29, 209, 161],
            Shape3D::Cone => [254, 202, 87],
            _ => [130, 170, 255],
        };
        self.clips.push(TimelineClip {
            id,
            track: TrackType::Scene3D,
            title: shape.label().into(),
            start_sec: self.playhead_sec,
            duration_sec: 4.5,
            color,
            shape,
            start_t: Transform3D::default(),
            end_t: Transform3D {
                x: 0.6,
                rot_y_deg: 210.0,
                scale: 1.2,
                ..Default::default()
            },
            text_overlay: String::new(),
            transition: TransitionType::Fade,
            filter: FilterType::None,
            volume: 1.0,
            media_path: None,
        });
        self.selected_clip_id = Some(id);
    }

    fn add_text_clip(&mut self) {
        self.next_clip_id += 1;
        let id = self.next_clip_id;
        self.clips.push(TimelineClip {
            id,
            track: TrackType::Text,
            title: "Título Nuevo".into(),
            start_sec: self.playhead_sec,
            duration_sec: 3.5,
            color: [254, 202, 87],
            shape: Shape3D::None,
            start_t: Transform3D::default(),
            end_t: Transform3D::default(),
            text_overlay: "NUEVO TÍTULO DE SERIE".into(),
            transition: TransitionType::Slide,
            filter: FilterType::None,
            volume: 1.0,
            media_path: None,
        });
        self.selected_clip_id = Some(id);
    }

    fn add_audio_clip(&mut self, title: &str, path: Option<String>) {
        self.next_clip_id += 1;
        let id = self.next_clip_id;
        self.clips.push(TimelineClip {
            id,
            track: TrackType::Audio,
            title: title.into(),
            start_sec: self.playhead_sec,
            duration_sec: 6.0,
            color: [29, 209, 161],
            shape: Shape3D::None,
            start_t: Transform3D::default(),
            end_t: Transform3D::default(),
            text_overlay: String::new(),
            transition: TransitionType::None,
            filter: FilterType::None,
            volume: 0.85,
            media_path: path,
        });
        self.selected_clip_id = Some(id);
    }

    fn add_media_clip(&mut self, path: &str) {
        let name = PathBuf::from(path)
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("Archivo Local")
            .to_string();
        let lower = name.to_lowercase();
        if lower.ends_with(".wav") || lower.ends_with(".mp3") {
            self.add_audio_clip(&name, Some(path.into()));
            return;
        }
        self.next_clip_id += 1;
        let id = self.next_clip_id;
        self.clips.push(TimelineClip {
            id,
            track: TrackType::VideoImage,
            title: name,
            start_sec: self.playhead_sec,
            duration_sec: 5.0,
            color: [0, 210, 211],
            shape: Shape3D::None,
            start_t: Transform3D::default(),
            end_t: Transform3D::default(),
            text_overlay: String::new(),
            transition: TransitionType::Fade,
            filter: FilterType::None,
            volume: 1.0,
            media_path: Some(path.into()),
        });
        self.selected_clip_id = Some(id);
    }

    fn perform_export(&mut self) {
        let dir = export_directory();
        let safe_name = self
            .project_title
            .trim()
            .replace(' ', "_")
            .chars()
            .filter(|c| c.is_alphanumeric() || *c == '_' || *c == '-')
            .collect::<String>();
        let stem = if safe_name.is_empty() {
            "ClipAnim_Export".to_string()
        } else {
            safe_name
        };
        let file_path = dir.join(format!("{stem}.{}", self.export_format.ext()));

        let active_3d = self
            .clips
            .iter()
            .find(|c| {
                c.track == TrackType::Scene3D
                    && c.shape != Shape3D::None
                    && self.playhead_sec >= c.start_sec
                    && self.playhead_sec <= c.end_sec()
            })
            .or_else(|| self.clips.iter().find(|c| c.track == TrackType::Scene3D));

        let (shape, t) = if let Some(c) = active_3d {
            let p = ((self.playhead_sec - c.start_sec) / c.duration_sec.max(0.05)).clamp(0.0, 1.0);
            (c.shape, interpolate_transform(c.start_t, c.end_t, p))
        } else {
            (Shape3D::Cube, Transform3D::default())
        };

        let result = match self.export_format {
            ExportFormat::Obj3D => fs::write(&file_path, generate_shape_obj(&stem, shape, t)),
            ExportFormat::Gltf3D => fs::write(&file_path, generate_shape_gltf(&stem, shape, t)),
            ExportFormat::WavAudio => {
                let wav = generate_wav_bytes(self.total_duration_sec().min(15.0), 0.85);
                fs::write(&file_path, wav)
            }
            ExportFormat::BmpFrame => {
                let (w, h) = if self.aspect_ratio == "9:16" {
                    (540, 960)
                } else {
                    (960, 540)
                };
                let pixels = render_frame_pixels(w, h, &self.clips, self.playhead_sec, &self.camera);
                let bmp = generate_bmp_bytes(w, h, &pixels);
                fs::write(&file_path, bmp)
            }
        };

        self.export_status = match result {
            Ok(_) => format!("Exportado correctamente en:\n{}", file_path.display()),
            Err(e) => format!("Error al exportar: {e}"),
        };
    }

    fn render_login_screen(&mut self, ctx: &egui::Context) {
        egui::CentralPanel::default()
            .frame(egui::Frame::new().fill(BG_OBSIDIAN))
            .show(ctx, |ui| {
                ui.vertical_centered(|ui| {
                    ui.add_space((ui.available_height() * 0.16).max(40.0));
                    egui::Frame::new()
                        .fill(BG_SLATE)
                        .stroke(Stroke::new(1.2, BORDER_SUBTLE))
                        .corner_radius(CornerRadius::same(18))
                        .inner_margin(egui::Margin::same(28))
                        .show(ui, |ui| {
                            ui.set_width(420.0);
                            ui.vertical_centered(|ui| {
                                egui::Frame::new()
                                    .fill(ACCENT_VIOLET.gamma_multiply(0.2))
                                    .corner_radius(CornerRadius::same(20))
                                    .inner_margin(egui::Margin::symmetric(14, 6))
                                    .show(ui, |ui| {
                                        ui.label(
                                            RichText::new("ESTUDIO DE VIDEO & 3D • WINDOWS")
                                                .small()
                                                .color(ACCENT_CYAN)
                                                .strong(),
                                        );
                                    });
                                ui.add_space(10.0);
                                ui.label(
                                    RichText::new("ClipAnim Studio")
                                        .size(28.0)
                                        .strong()
                                        .color(TEXT_PRIMARY),
                                );
                                ui.add_space(4.0);
                                let subtitle = if self.has_saved_profile {
                                    "Ingresá tu Nombre y Contraseña para abrir tus proyectos"
                                } else {
                                    "Creá tu Nombre y Contraseña (guardado local portable)"
                                };
                                ui.label(RichText::new(subtitle).color(TEXT_MUTED));
                            });

                            ui.add_space(20.0);
                            ui.label(RichText::new("Nombre de usuario").color(TEXT_MUTED).small());
                            ui.add_sized(
                                [420.0, 36.0],
                                egui::TextEdit::singleline(&mut self.username)
                                    .hint_text("Ej: Facundo"),
                            );
                            ui.add_space(10.0);
                            ui.label(RichText::new("Contraseña").color(TEXT_MUTED).small());
                            let pass_resp = ui.add_sized(
                                [420.0, 36.0],
                                egui::TextEdit::singleline(&mut self.password)
                                    .password(true)
                                    .hint_text("Mínimo 4 caracteres"),
                            );
                            if pass_resp.lost_focus()
                                && ui.input(|i| i.key_pressed(egui::Key::Enter))
                            {
                                self.try_login();
                            }

                            if !self.auth_error.is_empty() {
                                ui.add_space(10.0);
                                egui::Frame::new()
                                    .fill(Color32::from_rgba_unmultiplied(255, 94, 108, 35))
                                    .corner_radius(CornerRadius::same(8))
                                    .inner_margin(egui::Margin::same(10))
                                    .show(ui, |ui| {
                                        ui.label(
                                            RichText::new(&self.auth_error)
                                                .color(Color32::from_rgb(255, 130, 140)),
                                        );
                                    });
                            }

                            ui.add_space(18.0);
                            let btn_text = if self.has_saved_profile {
                                "Ingresar al Estudio"
                            } else {
                                "Crear Cuenta e Ingresar"
                            };
                            if ui
                                .add_sized([420.0, 42.0], primary_button(btn_text))
                                .clicked()
                            {
                                self.try_login();
                            }
                        });
                });
            });
    }
}

impl eframe::App for ClipAnimWindowsApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        if !self.authenticated {
            self.render_login_screen(ctx);
            return;
        }

        // Support drag-and-drop media files into Windows studio
        let dropped: Vec<PathBuf> = ctx.input(|i| {
            i.raw
                .dropped_files
                .iter()
                .filter_map(|f| f.path.clone())
                .collect()
        });
        for p in dropped {
            if let Some(s) = p.to_str() {
                self.add_media_clip(s);
            }
        }

        let total_dur = self.total_duration_sec();
        if self.is_playing {
            let dt = ctx.input(|i| i.stable_dt).clamp(0.001, 0.05);
            self.playhead_sec += dt;
            if self.playhead_sec >= total_dur {
                self.playhead_sec = 0.0;
            }
            ctx.request_repaint();
        }

        // Top Navigation & Export Bar
        egui::TopBottomPanel::top("studio_top_bar")
            .exact_height(56.0)
            .frame(
                egui::Frame::new()
                    .fill(BG_SLATE)
                    .stroke(Stroke::new(1.0, BORDER_SUBTLE))
                    .inner_margin(egui::Margin::symmetric(16, 10)),
            )
            .show(ctx, |ui| {
                ui.horizontal_centered(|ui| {
                    ui.label(
                        RichText::new("ClipAnim Studio")
                            .size(19.0)
                            .strong()
                            .color(ACCENT_CYAN),
                    );
                    ui.separator();
                    ui.add(
                        egui::TextEdit::singleline(&mut self.project_title)
                            .desired_width(210.0),
                    );
                    if ui
                        .add(subtle_button(if self.aspect_ratio == "16:9" {
                            "16:9 Horizontal"
                        } else {
                            "9:16 Vertical"
                        }))
                        .clicked()
                    {
                        self.aspect_ratio = if self.aspect_ratio == "16:9" {
                            "9:16".into()
                        } else {
                            "16:9".into()
                        };
                    }

                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui.add(primary_button("Exportar")).clicked() {
                            self.show_export_modal = true;
                        }
                        if ui.add(subtle_button("Cerrar Sesión")).clicked() {
                            self.authenticated = false;
                            self.password.clear();
                        }
                        ui.label(
                            RichText::new(format!("Usuario: {}", self.username))
                                .color(ACCENT_GOLD),
                        );
                    });
                });
            });

        // Bottom Interactive Multi-Track Timeline
        egui::TopBottomPanel::bottom("studio_timeline")
            .resizable(true)
            .default_height(235.0)
            .min_height(195.0)
            .frame(
                egui::Frame::new()
                    .fill(BG_SLATE)
                    .stroke(Stroke::new(1.0, BORDER_SUBTLE))
                    .inner_margin(egui::Margin::same(12)),
            )
            .show(ctx, |ui| {
                let action = render_timeline(
                    ui,
                    &mut self.clips,
                    &mut self.selected_clip_id,
                    &mut self.playhead_sec,
                    &mut self.is_playing,
                    total_dur,
                    &mut self.px_per_sec,
                );
                match action {
                    TimelineAction::SplitSelected => {
                        if let Some(sel_id) = self.selected_clip_id {
                            if let Some(idx) = self.clips.iter().position(|c| c.id == sel_id) {
                                let orig = self.clips[idx].clone();
                                if self.playhead_sec > orig.start_sec + 0.25
                                    && self.playhead_sec < orig.end_sec() - 0.25
                                {
                                    let first_dur = self.playhead_sec - orig.start_sec;
                                    let second_dur = orig.end_sec() - self.playhead_sec;
                                    self.clips[idx].duration_sec = first_dur;
                                    self.next_clip_id += 1;
                                    let mut second = orig;
                                    second.id = self.next_clip_id;
                                    second.title = format!("{} (2)", second.title);
                                    second.start_sec = self.playhead_sec;
                                    second.duration_sec = second_dur;
                                    self.clips.push(second);
                                }
                            }
                        }
                    }
                    TimelineAction::DuplicateSelected => {
                        if let Some(sel_id) = self.selected_clip_id {
                            if let Some(orig) = self.clips.iter().find(|c| c.id == sel_id).cloned()
                            {
                                self.next_clip_id += 1;
                                let mut dup = orig;
                                dup.id = self.next_clip_id;
                                dup.title = format!("{} (Copia)", dup.title);
                                dup.start_sec = dup.end_sec();
                                self.selected_clip_id = Some(dup.id);
                                self.clips.push(dup);
                            }
                        }
                    }
                    TimelineAction::DeleteSelected => {
                        if let Some(sel_id) = self.selected_clip_id {
                            self.clips.retain(|c| c.id != sel_id);
                            self.selected_clip_id = self.clips.first().map(|c| c.id);
                        }
                    }
                    TimelineAction::None => {}
                }
            });

        // Left Clipchamp-Style Tool Dock
        egui::SidePanel::left("studio_left_dock")
            .resizable(true)
            .default_width(275.0)
            .min_width(240.0)
            .frame(
                egui::Frame::new()
                    .fill(BG_SLATE)
                    .stroke(Stroke::new(1.0, BORDER_SUBTLE))
                    .inner_margin(egui::Margin::same(12)),
            )
            .show(ctx, |ui| {
                ui.horizontal_wrapped(|ui| {
                    for (tab, label) in [
                        (DockTab::Objects3D, "3D"),
                        (DockTab::AiDirector, "IA"),
                        (DockTab::Templates, "Series"),
                        (DockTab::MediaImport, "Local"),
                    ] {
                        let active = self.active_dock == tab;
                        let btn = if active {
                            primary_button(label)
                        } else {
                            subtle_button(label)
                        };
                        if ui.add(btn).clicked() {
                            self.active_dock = tab;
                        }
                    }
                });
                ui.separator();

                egui::ScrollArea::vertical().show(ui, |ui| match self.active_dock {
                    DockTab::Objects3D => {
                        ui.label(RichText::new("Objetos 3D (Blender-Lite)").strong());
                        ui.label(
                            RichText::new("Tocá un objeto para sumarlo en el cabezal:")
                                .small()
                                .color(TEXT_MUTED),
                        );
                        ui.add_space(6.0);
                        for shape in [
                            Shape3D::Character,
                            Shape3D::Cube,
                            Shape3D::Sphere,
                            Shape3D::Cylinder,
                            Shape3D::Cone,
                            Shape3D::Torus,
                        ] {
                            if ui
                                .add_sized([ui.available_width(), 34.0], subtle_button(shape.label()))
                                .clicked()
                            {
                                self.add_shape_clip(shape);
                            }
                        }
                        ui.add_space(10.0);
                        ui.label(RichText::new("Texto y Audio").strong());
                        if ui
                            .add_sized([ui.available_width(), 34.0], subtle_button("+ Título Animado"))
                            .clicked()
                        {
                            self.add_text_clip();
                        }
                        if ui
                            .add_sized(
                                [ui.available_width(), 34.0],
                                subtle_button("+ Pista Audio Synth"),
                            )
                            .clicked()
                        {
                            self.add_audio_clip("Audio Synth Studio", None);
                        }
                    }
                    DockTab::AiDirector => {
                        card_frame().show(ui, |ui| {
                            ui.label(
                                RichText::new("IA Generador de Escenas")
                                    .strong()
                                    .color(ACCENT_GOLD),
                            );
                            ui.label(
                                RichText::new("Describí tu animación y se crea en la línea de tiempo:")
                                    .small()
                                    .color(TEXT_MUTED),
                            );
                            ui.add(
                                egui::TextEdit::multiline(&mut self.ai_prompt)
                                    .desired_rows(3)
                                    .desired_width(f32::INFINITY),
                            );
                            if ui
                                .add_sized(
                                    [ui.available_width(), 38.0],
                                    cyan_button("Generar Escena IA"),
                                )
                                .clicked()
                            {
                                let created = generate_ai_scene_from_prompt(
                                    &self.ai_prompt,
                                    self.playhead_sec,
                                    &mut self.next_clip_id,
                                );
                                self.selected_clip_id = created.first().map(|c| c.id);
                                self.clips.extend(created);
                            }
                        });
                    }
                    DockTab::Templates => {
                        ui.label(RichText::new("Plantillas Rápidas").strong());
                        for (id, name, desc) in [
                            ("serie_3d", "Serie Animada 3D", "Personaje + Portal + Audio"),
                            ("short_viral", "Short / Reel 9:16", "Cubo Neon + Hook Viral"),
                            ("cyberpunk", "Intro Cyberpunk", "Toroide + Neo-Ciudad 2099"),
                        ] {
                            card_frame().show(ui, |ui| {
                                ui.label(RichText::new(name).strong().color(ACCENT_CYAN));
                                ui.label(RichText::new(desc).small().color(TEXT_MUTED));
                                if ui.add(subtle_button("Cargar Plantilla")).clicked() {
                                    self.clips = build_template_clips(id, &mut self.next_clip_id);
                                    self.selected_clip_id = self.clips.first().map(|c| c.id);
                                    self.playhead_sec = 0.0;
                                    if id == "short_viral" {
                                        self.aspect_ratio = "9:16".into();
                                    }
                                }
                            });
                        }
                    }
                    DockTab::MediaImport => {
                        card_frame().show(ui, |ui| {
                            ui.label(RichText::new("Importar desde PC").strong());
                            ui.label(
                                RichText::new("Arrastrá cualquier video, imagen o audio directo a esta ventana, o pegá la ruta:")
                                    .small()
                                    .color(TEXT_MUTED),
                            );
                            ui.text_edit_singleline(&mut self.import_path_input);
                            if ui
                                .add_sized(
                                    [ui.available_width(), 34.0],
                                    primary_button("Agregar a Línea de Tiempo"),
                                )
                                .clicked()
                                && !self.import_path_input.trim().is_empty()
                            {
                                let p = self.import_path_input.trim().to_string();
                                self.add_media_clip(&p);
                                self.import_path_input.clear();
                            }
                        });
                    }
                });
            });

        // Right Inspector Panel
        egui::SidePanel::right("studio_inspector")
            .resizable(true)
            .default_width(295.0)
            .min_width(260.0)
            .frame(
                egui::Frame::new()
                    .fill(BG_SLATE)
                    .stroke(Stroke::new(1.0, BORDER_SUBTLE))
                    .inner_margin(egui::Margin::same(12)),
            )
            .show(ctx, |ui| {
                ui.label(RichText::new("Inspector de Clip").size(17.0).strong());
                ui.separator();

                if let Some(sel_id) = self.selected_clip_id {
                    if let Some(clip) = self.clips.iter_mut().find(|c| c.id == sel_id) {
                        egui::ScrollArea::vertical().show(ui, |ui| {
                            ui.label(RichText::new("Nombre del clip").small().color(TEXT_MUTED));
                            ui.text_edit_singleline(&mut clip.title);

                            ui.add_space(6.0);
                            ui.label(RichText::new("Tiempo y Duración").small().color(TEXT_MUTED));
                            ui.add(
                                egui::Slider::new(&mut clip.start_sec, 0.0..=60.0).text("Inicio (s)"),
                            );
                            ui.add(
                                egui::Slider::new(&mut clip.duration_sec, 0.5..=25.0)
                                    .text("Duración (s)"),
                            );

                            if clip.track == TrackType::Text {
                                ui.add_space(6.0);
                                ui.label(RichText::new("Texto en Pantalla").small().color(TEXT_MUTED));
                                ui.text_edit_singleline(&mut clip.text_overlay);
                            }

                            if clip.track == TrackType::Scene3D {
                                ui.add_space(8.0);
                                card_frame().show(ui, |ui| {
                                    ui.label(
                                        RichText::new("Animación Keyframe Final")
                                            .strong()
                                            .color(ACCENT_GOLD),
                                    );
                                    ui.add(
                                        egui::Slider::new(&mut clip.end_t.x, -2.5..=2.5)
                                            .text("Posición X"),
                                    );
                                    ui.add(
                                        egui::Slider::new(&mut clip.end_t.y, -1.5..=1.5)
                                            .text("Posición Y"),
                                    );
                                    ui.add(
                                        egui::Slider::new(&mut clip.end_t.rot_y_deg, -360.0..=360.0)
                                            .text("Giro Y"),
                                    );
                                    ui.add(
                                        egui::Slider::new(&mut clip.end_t.scale, 0.3..=2.5)
                                            .text("Escala"),
                                    );
                                });
                            }

                            ui.add_space(8.0);
                            ui.label(RichText::new("Transición").small().color(TEXT_MUTED));
                            ui.horizontal_wrapped(|ui| {
                                for tr in TransitionType::ALL {
                                    if ui
                                        .selectable_label(clip.transition == tr, tr.label())
                                        .clicked()
                                    {
                                        clip.transition = tr;
                                    }
                                }
                            });

                            ui.add_space(6.0);
                            ui.label(RichText::new("Filtro Visual").small().color(TEXT_MUTED));
                            ui.horizontal_wrapped(|ui| {
                                for fl in FilterType::ALL {
                                    if ui.selectable_label(clip.filter == fl, fl.label()).clicked()
                                    {
                                        clip.filter = fl;
                                    }
                                }
                            });

                            ui.add_space(6.0);
                            ui.label(RichText::new("Color").small().color(TEXT_MUTED));
                            ui.horizontal(|ui| {
                                for rgb in [
                                    [124, 92, 255],
                                    [0, 210, 211],
                                    [255, 107, 157],
                                    [254, 202, 87],
                                    [29, 209, 161],
                                ] {
                                    let btn = egui::Button::new(" ")
                                        .fill(Color32::from_rgb(rgb[0], rgb[1], rgb[2]))
                                        .min_size(egui::vec2(28.0, 24.0))
                                        .corner_radius(CornerRadius::same(6));
                                    if ui.add(btn).clicked() {
                                        clip.color = rgb;
                                    }
                                }
                            });

                            if clip.track == TrackType::Audio {
                                ui.add_space(8.0);
                                ui.add(egui::Slider::new(&mut clip.volume, 0.0..=1.0).text("Volumen"));
                            }
                        });
                    }
                } else {
                    ui.label(
                        RichText::new("Seleccioná un clip en la línea de tiempo para editar sus keyframes, filtros o texto.")
                            .color(TEXT_MUTED),
                    );
                }
            });

        // Center 3D Cinema Viewport
        egui::CentralPanel::default()
            .frame(egui::Frame::new().fill(BG_OBSIDIAN).inner_margin(egui::Margin::same(12)))
            .show(ctx, |ui| {
                render_viewport(
                    ui,
                    &self.clips,
                    self.playhead_sec,
                    &self.aspect_ratio,
                    &mut self.camera,
                );
            });

        // Export Modal Window
        if self.show_export_modal {
            egui::Window::new("Exportar desde PC")
                .collapsible(false)
                .resizable(false)
                .anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0])
                .show(ctx, |ui| {
                    ui.set_width(410.0);
                    ui.label(
                        RichText::new("Elegí qué archivo querés generar en tu carpeta Descargas\\ClipAnimStudio:")
                            .color(TEXT_MUTED),
                    );
                    ui.add_space(10.0);
                    for fmt in ExportFormat::ALL {
                        if ui
                            .selectable_label(self.export_format == fmt, fmt.label())
                            .clicked()
                        {
                            self.export_format = fmt;
                        }
                    }
                    if !self.export_status.is_empty() {
                        ui.add_space(10.0);
                        ui.label(RichText::new(&self.export_status).color(ACCENT_EMERALD));
                    }
                    ui.add_space(14.0);
                    ui.horizontal(|ui| {
                        if ui.add(primary_button("Exportar Archivo")).clicked() {
                            self.perform_export();
                        }
                        if ui.add(subtle_button("Cerrar")).clicked() {
                            self.show_export_modal = false;
                        }
                    });
                });
        }

        let _ = (BG_CARD, ACCENT_MAGENTA);
    }
}

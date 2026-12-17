use clipanim_core::{generate_cube_obj, interpolate_transform, Shape3D, Transform3D};
use eframe::egui;
use std::fs;

fn main() -> eframe::Result<()> {
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default().with_inner_size([1180.0, 740.0]),
        ..Default::default()
    };
    eframe::run_native(
        "ClipAnim Studio (Windows • Rust)",
        options,
        Box::new(|_cc| Ok(Box::new(ClipAnimWindowsApp::default()))),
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
    playhead_progress: f32,
    is_playing: bool,
    active_shape: Shape3D,
    start_t: Transform3D,
    end_t: Transform3D,
    export_status: String,
}

fn portable_profile_path() -> std::path::PathBuf {
    std::env::current_exe()
        .ok()
        .and_then(|p| p.parent().map(|d| d.join("clipanim_profile.dat")))
        .unwrap_or_else(|| std::path::PathBuf::from("clipanim_profile.dat"))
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
        Self {
            authenticated: false,
            has_saved_profile: saved.is_some(),
            username: saved.map(|(u, _)| u).unwrap_or_default(),
            password: String::new(),
            auth_error: String::new(),
            project_title: "Mi Serie 3D".to_string(),
            aspect_ratio: "16:9".to_string(),
            playhead_progress: 0.25,
            is_playing: false,
            active_shape: Shape3D::Character,
            start_t: Transform3D::default(),
            end_t: Transform3D {
                x: 0.8,
                rot_y_deg: 180.0,
                scale: 1.25,
                ..Default::default()
            },
            export_status: String::new(),
        }
    }
}

impl eframe::App for ClipAnimWindowsApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        if !self.authenticated {
            egui::CentralPanel::default().show(ctx, |ui| {
                ui.vertical_centered(|ui| {
                    ui.add_space(90.0);
                    ui.heading("ClipAnim Studio • Ejecutable Portable Windows");
                    if self.has_saved_profile {
                        ui.label("Ingresá tu Nombre y Contraseña para abrir el estudio");
                    } else {
                        ui.label("Creá tu Nombre y Contraseña (guardado local junto al .exe)");
                    }
                    ui.add_space(20.0);
                    ui.horizontal(|ui| {
                        ui.label("Nombre:");
                        ui.text_edit_singleline(&mut self.username);
                    });
                    ui.horizontal(|ui| {
                        ui.label("Contraseña:");
                        ui.add(egui::TextEdit::singleline(&mut self.password).password(true));
                    });
                    if !self.auth_error.is_empty() {
                        ui.colored_label(egui::Color32::RED, &self.auth_error);
                    }
                    ui.add_space(12.0);
                    let btn_label = if self.has_saved_profile {
                        "Ingresar al Estudio"
                    } else {
                        "Crear Cuenta e Ingresar"
                    };
                    if ui.button(btn_label).clicked() {
                        let clean_user = self.username.trim().to_string();
                        if clean_user.len() < 2 || self.password.len() < 4 {
                            self.auth_error =
                                "Ingresá un nombre (mín. 2) y contraseña (mín. 4).".to_string();
                        } else if let Some((saved_user, saved_hash)) = load_saved_profile() {
                            if saved_user.eq_ignore_ascii_case(&clean_user)
                                && saved_hash == hash_secret(&clean_user, &self.password)
                            {
                                self.authenticated = true;
                                self.auth_error.clear();
                            } else {
                                self.auth_error = "Nombre o contraseña incorrectos.".to_string();
                            }
                        } else {
                            let hash = hash_secret(&clean_user, &self.password);
                            let _ = fs::write(
                                portable_profile_path(),
                                format!("{clean_user}\n{hash}\n"),
                            );
                            self.has_saved_profile = true;
                            self.authenticated = true;
                            self.auth_error.clear();
                        }
                    }
                });
            });
            return;
        }

        if self.is_playing {
            self.playhead_progress = (self.playhead_progress + 0.006) % 1.0;
            ctx.request_repaint();
        }

        egui::TopBottomPanel::top("top_bar").show(ctx, |ui| {
            ui.horizontal(|ui| {
                ui.heading(&self.project_title);
                ui.separator();
                ui.label(format!("Usuario: {}", self.username));
                ui.separator();
                if ui.button(format!("Formato: {}", self.aspect_ratio)).clicked() {
                    self.aspect_ratio = if self.aspect_ratio == "16:9" { "9:16" } else { "16:9" }.to_string();
                }
                if ui.button("Exportar Modelo .OBJ").clicked() {
                    let t = interpolate_transform(self.start_t, self.end_t, self.playhead_progress);
                    let obj = generate_cube_obj(&self.project_title, t);
                    match fs::write("clipanim_export.obj", obj) {
                        Ok(_) => self.export_status = "Exportado clipanim_export.obj en carpeta local.".to_string(),
                        Err(e) => self.export_status = format!("Error: {e}"),
                    }
                }
            });
        });

        egui::SidePanel::right("inspector").min_width(260.0).show(ctx, |ui| {
            ui.heading("Objetos 3D (Blender-Lite)");
            ui.horizontal_wrapped(|ui| {
                for (shape, label) in [
                    (Shape3D::Character, "Personaje"),
                    (Shape3D::Cube, "Cubo"),
                    (Shape3D::Sphere, "Esfera"),
                    (Shape3D::Torus, "Toroide"),
                ] {
                    if ui.selectable_label(self.active_shape == shape, label).clicked() {
                        self.active_shape = shape;
                    }
                }
            });
            ui.separator();
            ui.label("Keyframe Final");
            ui.add(egui::Slider::new(&mut self.end_t.x, -2.0..=2.0).text("Posición X"));
            ui.add(egui::Slider::new(&mut self.end_t.rot_y_deg, -360.0..=360.0).text("Rotación Y"));
            ui.add(egui::Slider::new(&mut self.end_t.scale, 0.3..=2.5).text("Escala"));
            if !self.export_status.is_empty() {
                ui.separator();
                ui.colored_label(egui::Color32::LIGHT_GREEN, &self.export_status);
            }
        });

        egui::TopBottomPanel::bottom("timeline").min_height(130.0).show(ctx, |ui| {
            ui.horizontal(|ui| {
                if ui.button(if self.is_playing { "Pausar" } else { "Reproducir" }).clicked() {
                    self.is_playing = !self.is_playing;
                }
                ui.add(egui::Slider::new(&mut self.playhead_progress, 0.0..=1.0).text("Cabezal"));
            });
            ui.label("Pista 3D  |  ◆ Inicio -------------------- ◆ Final");
            ui.label("Pista Video / IA  |  [ Escena generada ]");
            ui.label("Pista Audio  |  [ Synth MP3 / WAV ]");
        });

        egui::CentralPanel::default().show(ctx, |ui| {
            let t = interpolate_transform(self.start_t, self.end_t, self.playhead_progress);
            ui.centered_and_justified(|ui| {
                ui.label(format!(
                    "Vista Previa 3D ({})\nObjeto: {:?}\nX: {:.2} | RotY: {:.1}° | Escala: {:.2}",
                    self.aspect_ratio, self.active_shape, t.x, t.rot_y_deg, t.scale
                ));
            });
        });
    }
}

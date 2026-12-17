use clipanim_core::{Shape3D, Transform3D};
use eframe::egui::Color32;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum TrackType {
    Scene3D,
    VideoImage,
    Text,
    Audio,
}

impl TrackType {
    pub const ALL: [TrackType; 4] = [
        TrackType::Scene3D,
        TrackType::VideoImage,
        TrackType::Text,
        TrackType::Audio,
    ];

    pub fn label(self) -> &'static str {
        match self {
            TrackType::Scene3D => "Escena 3D",
            TrackType::VideoImage => "Video / Imagen",
            TrackType::Text => "Texto / Títulos",
            TrackType::Audio => "Audio / SFX",
        }
    }

    pub fn accent(self) -> Color32 {
        match self {
            TrackType::Scene3D => Color32::from_rgb(124, 92, 255),
            TrackType::VideoImage => Color32::from_rgb(0, 210, 211),
            TrackType::Text => Color32::from_rgb(254, 202, 87),
            TrackType::Audio => Color32::from_rgb(29, 209, 161),
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum TransitionType {
    None,
    Fade,
    Slide,
    Zoom,
}

impl TransitionType {
    pub const ALL: [TransitionType; 4] = [
        TransitionType::None,
        TransitionType::Fade,
        TransitionType::Slide,
        TransitionType::Zoom,
    ];

    pub fn label(self) -> &'static str {
        match self {
            TransitionType::None => "Sin transición",
            TransitionType::Fade => "Fundido",
            TransitionType::Slide => "Deslizar",
            TransitionType::Zoom => "Zoom",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FilterType {
    None,
    AnimeCel,
    Cyberpunk,
    Vintage,
    Cinema,
}

impl FilterType {
    pub const ALL: [FilterType; 5] = [
        FilterType::None,
        FilterType::AnimeCel,
        FilterType::Cyberpunk,
        FilterType::Vintage,
        FilterType::Cinema,
    ];

    pub fn label(self) -> &'static str {
        match self {
            FilterType::None => "Original",
            FilterType::AnimeCel => "Anime Cel",
            FilterType::Cyberpunk => "Cyberpunk",
            FilterType::Vintage => "Vintage 35mm",
            FilterType::Cinema => "Cine HDR",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ExportFormat {
    Obj3D,
    Gltf3D,
    BmpFrame,
    WavAudio,
}

impl ExportFormat {
    pub const ALL: [ExportFormat; 4] = [
        ExportFormat::Obj3D,
        ExportFormat::Gltf3D,
        ExportFormat::BmpFrame,
        ExportFormat::WavAudio,
    ];

    pub fn label(self) -> &'static str {
        match self {
            ExportFormat::Obj3D => "Modelo 3D Wavefront (.obj)",
            ExportFormat::Gltf3D => "Modelo 3D glTF 2.0 (.gltf)",
            ExportFormat::BmpFrame => "Fotograma Render 3D (.bmp)",
            ExportFormat::WavAudio => "Pista de Audio Synth (.wav)",
        }
    }

    pub fn ext(self) -> &'static str {
        match self {
            ExportFormat::Obj3D => "obj",
            ExportFormat::Gltf3D => "gltf",
            ExportFormat::BmpFrame => "bmp",
            ExportFormat::WavAudio => "wav",
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum DockTab {
    Objects3D,
    AiDirector,
    Templates,
    MediaImport,
}

#[derive(Clone, Debug)]
pub struct TimelineClip {
    pub id: u64,
    pub track: TrackType,
    pub title: String,
    pub start_sec: f32,
    pub duration_sec: f32,
    pub color: [u8; 3],
    pub shape: Shape3D,
    pub start_t: Transform3D,
    pub end_t: Transform3D,
    pub text_overlay: String,
    pub transition: TransitionType,
    pub filter: FilterType,
    pub volume: f32,
    pub media_path: Option<String>,
}

impl TimelineClip {
    pub fn end_sec(&self) -> f32 {
        self.start_sec + self.duration_sec
    }

    pub fn color32(&self) -> Color32 {
        Color32::from_rgb(self.color[0], self.color[1], self.color[2])
    }
}

pub fn build_template_clips(template_id: &str, next_id: &mut u64) -> Vec<TimelineClip> {
    let mut alloc = || {
        *next_id += 1;
        *next_id
    };
    match template_id {
        "short_viral" => vec![
            TimelineClip {
                id: alloc(),
                track: TrackType::Scene3D,
                title: "Cubo Neon Dinámico".into(),
                start_sec: 0.0,
                duration_sec: 6.0,
                color: [255, 107, 157],
                shape: Shape3D::Cube,
                start_t: Transform3D { rot_x_deg: 15.0, rot_y_deg: 0.0, scale: 0.9, ..Default::default() },
                end_t: Transform3D { rot_x_deg: 45.0, rot_y_deg: 360.0, scale: 1.35, ..Default::default() },
                text_overlay: String::new(),
                transition: TransitionType::Zoom,
                filter: FilterType::Cyberpunk,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Text,
                title: "Hook Viral".into(),
                start_sec: 0.2,
                duration_sec: 4.5,
                color: [254, 202, 87],
                shape: Shape3D::None,
                start_t: Transform3D::default(),
                end_t: Transform3D::default(),
                text_overlay: "¡MIRÁ ESTA ANIMACIÓN 3D!".into(),
                transition: TransitionType::Fade,
                filter: FilterType::None,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Audio,
                title: "Beat Electrónico".into(),
                start_sec: 0.0,
                duration_sec: 6.0,
                color: [29, 209, 161],
                shape: Shape3D::None,
                start_t: Transform3D::default(),
                end_t: Transform3D::default(),
                text_overlay: String::new(),
                transition: TransitionType::None,
                filter: FilterType::None,
                volume: 0.85,
                media_path: None,
            },
        ],
        "cyberpunk" => vec![
            TimelineClip {
                id: alloc(),
                track: TrackType::Scene3D,
                title: "Portal Toroide".into(),
                start_sec: 0.0,
                duration_sec: 7.0,
                color: [0, 210, 211],
                shape: Shape3D::Torus,
                start_t: Transform3D { rot_x_deg: 20.0, rot_y_deg: 0.0, scale: 0.75, ..Default::default() },
                end_t: Transform3D { rot_x_deg: 80.0, rot_y_deg: 360.0, scale: 1.4, ..Default::default() },
                text_overlay: String::new(),
                transition: TransitionType::Zoom,
                filter: FilterType::Cyberpunk,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Text,
                title: "Intro Cyberpunk".into(),
                start_sec: 0.4,
                duration_sec: 4.5,
                color: [0, 210, 211],
                shape: Shape3D::None,
                start_t: Transform3D::default(),
                end_t: Transform3D::default(),
                text_overlay: "NEO-CIUDAD 2099".into(),
                transition: TransitionType::Slide,
                filter: FilterType::Cyberpunk,
                volume: 1.0,
                media_path: None,
            },
        ],
        _ => vec![
            TimelineClip {
                id: alloc(),
                track: TrackType::Scene3D,
                title: "Protagonista 3D".into(),
                start_sec: 0.0,
                duration_sec: 5.5,
                color: [124, 92, 255],
                shape: Shape3D::Character,
                start_t: Transform3D { x: -0.9, y: 0.0, rot_x_deg: 12.0, rot_y_deg: -35.0, scale: 1.0, ..Default::default() },
                end_t: Transform3D { x: 0.7, y: 0.15, rot_x_deg: 18.0, rot_y_deg: 45.0, scale: 1.15, ..Default::default() },
                text_overlay: String::new(),
                transition: TransitionType::Fade,
                filter: FilterType::Cinema,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Scene3D,
                title: "Portal Toroide".into(),
                start_sec: 5.0,
                duration_sec: 5.5,
                color: [0, 210, 211],
                shape: Shape3D::Torus,
                start_t: Transform3D { rot_x_deg: 15.0, rot_y_deg: 0.0, scale: 0.7, ..Default::default() },
                end_t: Transform3D { rot_x_deg: 75.0, rot_y_deg: 360.0, scale: 1.35, ..Default::default() },
                text_overlay: String::new(),
                transition: TransitionType::Zoom,
                filter: FilterType::Cyberpunk,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Text,
                title: "Título Episodio".into(),
                start_sec: 0.3,
                duration_sec: 4.0,
                color: [254, 202, 87],
                shape: Shape3D::None,
                start_t: Transform3D::default(),
                end_t: Transform3D::default(),
                text_overlay: "EPISODIO 1 • EL ORIGEN".into(),
                transition: TransitionType::Slide,
                filter: FilterType::None,
                volume: 1.0,
                media_path: None,
            },
            TimelineClip {
                id: alloc(),
                track: TrackType::Audio,
                title: "Synth Cinematográfico".into(),
                start_sec: 0.0,
                duration_sec: 10.5,
                color: [29, 209, 161],
                shape: Shape3D::None,
                start_t: Transform3D::default(),
                end_t: Transform3D::default(),
                text_overlay: String::new(),
                transition: TransitionType::None,
                filter: FilterType::None,
                volume: 0.8,
                media_path: None,
            },
        ],
    }
}

pub fn generate_ai_scene_from_prompt(
    prompt: &str,
    playhead_sec: f32,
    next_id: &mut u64,
) -> Vec<TimelineClip> {
    let lower = prompt.to_lowercase();
    let shape = if lower.contains("robot") || lower.contains("personaje") || lower.contains("heroe") || lower.contains("héroe") {
        Shape3D::Character
    } else if lower.contains("portal") || lower.contains("anillo") || lower.contains("dona") {
        Shape3D::Torus
    } else if lower.contains("planeta") || lower.contains("esfera") || lower.contains("luna") {
        Shape3D::Sphere
    } else if lower.contains("cohete") || lower.contains("piramide") || lower.contains("cono") {
        Shape3D::Cone
    } else if lower.contains("torre") || lower.contains("cilindro") {
        Shape3D::Cylinder
    } else {
        Shape3D::Cube
    };

    let filter = if lower.contains("cyber") || lower.contains("neon") || lower.contains("futur") {
        FilterType::Cyberpunk
    } else if lower.contains("anime") || lower.contains("cartoon") {
        FilterType::AnimeCel
    } else if lower.contains("retro") || lower.contains("80") || lower.contains("vintage") {
        FilterType::Vintage
    } else {
        FilterType::Cinema
    };

    let color = match filter {
        FilterType::Cyberpunk => [0, 210, 211],
        FilterType::AnimeCel => [255, 107, 157],
        FilterType::Vintage => [254, 202, 87],
        _ => [124, 92, 255],
    };

    let title_text = prompt
        .trim()
        .chars()
        .take(28)
        .collect::<String>()
        .to_uppercase();

    *next_id += 1;
    let id1 = *next_id;
    *next_id += 1;
    let id2 = *next_id;

    vec![
        TimelineClip {
            id: id1,
            track: TrackType::Scene3D,
            title: format!("IA: {}", shape.label()),
            start_sec: playhead_sec,
            duration_sec: 5.0,
            color,
            shape,
            start_t: Transform3D {
                x: -0.85,
                y: -0.1,
                rot_x_deg: 10.0,
                rot_y_deg: -45.0,
                scale: 0.85,
                ..Default::default()
            },
            end_t: Transform3D {
                x: 0.85,
                y: 0.2,
                rot_x_deg: 25.0,
                rot_y_deg: 215.0,
                scale: 1.25,
                ..Default::default()
            },
            text_overlay: String::new(),
            transition: TransitionType::Zoom,
            filter,
            volume: 1.0,
            media_path: None,
        },
        TimelineClip {
            id: id2,
            track: TrackType::Text,
            title: "Subtítulo IA".into(),
            start_sec: playhead_sec + 0.2,
            duration_sec: 4.0,
            color: [254, 202, 87],
            shape: Shape3D::None,
            start_t: Transform3D::default(),
            end_t: Transform3D::default(),
            text_overlay: if title_text.is_empty() {
                "ESCENA GENERADA POR IA".into()
            } else {
                title_text
            },
            transition: TransitionType::Fade,
            filter,
            volume: 1.0,
            media_path: None,
        },
    ]
}

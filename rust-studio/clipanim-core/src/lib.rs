use std::f32::consts::PI;
use std::fmt::Write as _;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Shape3D {
    None,
    Cube,
    Sphere,
    Cylinder,
    Cone,
    Torus,
    Character,
}

impl Shape3D {
    pub fn label(self) -> &'static str {
        match self {
            Shape3D::None => "Ninguno",
            Shape3D::Cube => "Cubo 3D",
            Shape3D::Sphere => "Esfera 3D",
            Shape3D::Cylinder => "Cilindro 3D",
            Shape3D::Cone => "Cono 3D",
            Shape3D::Torus => "Toroide 3D",
            Shape3D::Character => "Personaje 3D",
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Transform3D {
    pub x: f32,
    pub y: f32,
    pub z: f32,
    pub rot_x_deg: f32,
    pub rot_y_deg: f32,
    pub rot_z_deg: f32,
    pub scale: f32,
}

impl Default for Transform3D {
    fn default() -> Self {
        Self {
            x: 0.0,
            y: 0.0,
            z: 0.0,
            rot_x_deg: 18.0,
            rot_y_deg: 25.0,
            rot_z_deg: 0.0,
            scale: 1.0,
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Vec3 {
    pub x: f32,
    pub y: f32,
    pub z: f32,
}

impl Vec3 {
    pub fn new(x: f32, y: f32, z: f32) -> Self {
        Self { x, y, z }
    }

    pub fn sub(self, o: Self) -> Self {
        Self::new(self.x - o.x, self.y - o.y, self.z - o.z)
    }

    pub fn cross(self, o: Self) -> Self {
        Self::new(
            self.y * o.z - self.z * o.y,
            self.z * o.x - self.x * o.z,
            self.x * o.y - self.y * o.x,
        )
    }

    pub fn dot(self, o: Self) -> f32 {
        self.x * o.x + self.y * o.y + self.z * o.z
    }

    pub fn normalized(self) -> Self {
        let len = (self.x * self.x + self.y * self.y + self.z * self.z).sqrt();
        if len < 1e-6 {
            Self::new(0.0, 0.0, 1.0)
        } else {
            Self::new(self.x / len, self.y / len, self.z / len)
        }
    }
}

#[derive(Clone, Debug)]
pub struct Mesh3D {
    pub vertices: Vec<Vec3>,
    pub faces: Vec<[usize; 3]>,
}

impl Mesh3D {
    fn append_box(&mut self, cx: f32, cy: f32, cz: f32, hx: f32, hy: f32, hz: f32) {
        let base = self.vertices.len();
        let corners = [
            Vec3::new(cx - hx, cy - hy, cz + hz),
            Vec3::new(cx + hx, cy - hy, cz + hz),
            Vec3::new(cx + hx, cy + hy, cz + hz),
            Vec3::new(cx - hx, cy + hy, cz + hz),
            Vec3::new(cx - hx, cy - hy, cz - hz),
            Vec3::new(cx + hx, cy - hy, cz - hz),
            Vec3::new(cx + hx, cy + hy, cz - hz),
            Vec3::new(cx - hx, cy + hy, cz - hz),
        ];
        self.vertices.extend_from_slice(&corners);
        let box_faces = [
            [0, 1, 2], [0, 2, 3],
            [5, 4, 7], [5, 7, 6],
            [1, 5, 6], [1, 6, 2],
            [4, 0, 3], [4, 3, 7],
            [3, 2, 6], [3, 6, 7],
            [4, 5, 1], [4, 1, 0],
        ];
        for [a, b, c] in box_faces {
            self.faces.push([base + a, base + b, base + c]);
        }
    }
}

pub fn build_mesh(shape: Shape3D) -> Mesh3D {
    let mut mesh = Mesh3D {
        vertices: Vec::new(),
        faces: Vec::new(),
    };
    match shape {
        Shape3D::None => {}
        Shape3D::Cube => {
            mesh.append_box(0.0, 0.0, 0.0, 0.6, 0.6, 0.6);
        }
        Shape3D::Character => {
            // Head
            mesh.append_box(0.0, 0.72, 0.0, 0.24, 0.24, 0.24);
            // Visor
            mesh.append_box(0.0, 0.75, 0.25, 0.17, 0.07, 0.04);
            // Torso
            mesh.append_box(0.0, 0.14, 0.0, 0.30, 0.34, 0.18);
            // Left & right arms
            mesh.append_box(-0.44, 0.16, 0.0, 0.10, 0.30, 0.11);
            mesh.append_box(0.44, 0.16, 0.0, 0.10, 0.30, 0.11);
            // Left & right legs
            mesh.append_box(-0.15, -0.50, 0.0, 0.11, 0.28, 0.12);
            mesh.append_box(0.15, -0.50, 0.0, 0.11, 0.28, 0.12);
        }
        Shape3D::Sphere => {
            let stacks = 10usize;
            let slices = 14usize;
            let r = 0.72f32;
            for i in 0..=stacks {
                let phi = PI * (i as f32) / (stacks as f32);
                let y = r * phi.cos();
                let ring_r = r * phi.sin();
                for j in 0..=slices {
                    let theta = 2.0 * PI * (j as f32) / (slices as f32);
                    mesh.vertices
                        .push(Vec3::new(ring_r * theta.cos(), y, ring_r * theta.sin()));
                }
            }
            let stride = slices + 1;
            for i in 0..stacks {
                for j in 0..slices {
                    let a = i * stride + j;
                    let b = a + stride;
                    mesh.faces.push([a, b, a + 1]);
                    mesh.faces.push([a + 1, b, b + 1]);
                }
            }
        }
        Shape3D::Cylinder => {
            let segs = 16usize;
            let r = 0.55f32;
            let h = 0.72f32;
            let top_center = 0usize;
            mesh.vertices.push(Vec3::new(0.0, h, 0.0));
            let bot_center = 1usize;
            mesh.vertices.push(Vec3::new(0.0, -h, 0.0));
            for i in 0..segs {
                let a = 2.0 * PI * (i as f32) / (segs as f32);
                let (s, c) = a.sin_cos();
                mesh.vertices.push(Vec3::new(r * c, h, r * s));
                mesh.vertices.push(Vec3::new(r * c, -h, r * s));
            }
            for i in 0..segs {
                let next = (i + 1) % segs;
                let t0 = 2 + i * 2;
                let b0 = t0 + 1;
                let t1 = 2 + next * 2;
                let b1 = t1 + 1;
                mesh.faces.push([top_center, t1, t0]);
                mesh.faces.push([bot_center, b0, b1]);
                mesh.faces.push([t0, t1, b1]);
                mesh.faces.push([t0, b1, b0]);
            }
        }
        Shape3D::Cone => {
            let segs = 16usize;
            let r = 0.68f32;
            let h = 0.80f32;
            let apex = 0usize;
            mesh.vertices.push(Vec3::new(0.0, h, 0.0));
            let bot_center = 1usize;
            mesh.vertices.push(Vec3::new(0.0, -h, 0.0));
            for i in 0..segs {
                let a = 2.0 * PI * (i as f32) / (segs as f32);
                mesh.vertices
                    .push(Vec3::new(r * a.cos(), -h, r * a.sin()));
            }
            for i in 0..segs {
                let next = (i + 1) % segs;
                let p0 = 2 + i;
                let p1 = 2 + next;
                mesh.faces.push([apex, p1, p0]);
                mesh.faces.push([bot_center, p0, p1]);
            }
        }
        Shape3D::Torus => {
            let major = 16usize;
            let minor = 10usize;
            let r_maj = 0.62f32;
            let r_min = 0.24f32;
            for i in 0..=major {
                let u = 2.0 * PI * (i as f32) / (major as f32);
                let (su, cu) = u.sin_cos();
                for j in 0..=minor {
                    let v = 2.0 * PI * (j as f32) / (minor as f32);
                    let (sv, cv) = v.sin_cos();
                    let ring = r_maj + r_min * cv;
                    mesh.vertices
                        .push(Vec3::new(ring * cu, r_min * sv, ring * su));
                }
            }
            let stride = minor + 1;
            for i in 0..major {
                for j in 0..minor {
                    let a = i * stride + j;
                    let b = a + stride;
                    mesh.faces.push([a, b, a + 1]);
                    mesh.faces.push([a + 1, b, b + 1]);
                }
            }
        }
    }
    mesh
}

pub fn transform_point(v: Vec3, t: Transform3D) -> Vec3 {
    let sx = v.x * t.scale;
    let sy = v.y * t.scale;
    let sz = v.z * t.scale;

    let (sxr, cxr) = t.rot_x_deg.to_radians().sin_cos();
    let y1 = sy * cxr - sz * sxr;
    let z1 = sy * sxr + sz * cxr;

    let (syr, cyr) = t.rot_y_deg.to_radians().sin_cos();
    let x2 = sx * cyr + z1 * syr;
    let z2 = -sx * syr + z1 * cyr;

    let (szr, czr) = t.rot_z_deg.to_radians().sin_cos();
    let x3 = x2 * czr - y1 * szr;
    let y3 = x2 * szr + y1 * czr;

    Vec3::new(x3 + t.x, y3 + t.y, z2 + t.z)
}

pub fn ease_in_out_cubic(t: f32) -> f32 {
    let c = t.clamp(0.0, 1.0);
    if c < 0.5 {
        4.0 * c * c * c
    } else {
        let f = -2.0 * c + 2.0;
        1.0 - (f * f * f) / 2.0
    }
}

pub fn interpolate_transform(start: Transform3D, end: Transform3D, progress: f32) -> Transform3D {
    let t = ease_in_out_cubic(progress);
    let lerp = |a: f32, b: f32| a + (b - a) * t;
    Transform3D {
        x: lerp(start.x, end.x),
        y: lerp(start.y, end.y),
        z: lerp(start.z, end.z),
        rot_x_deg: lerp(start.rot_x_deg, end.rot_x_deg),
        rot_y_deg: lerp(start.rot_y_deg, end.rot_y_deg),
        rot_z_deg: lerp(start.rot_z_deg, end.rot_z_deg),
        scale: lerp(start.scale, end.scale).clamp(0.05, 20.0),
    }
}

pub fn generate_shape_obj(name: &str, shape: Shape3D, t: Transform3D) -> String {
    let mesh = build_mesh(if shape == Shape3D::None { Shape3D::Cube } else { shape });
    let mut out = String::new();
    let _ = writeln!(out, "# ClipAnim Studio 3D OBJ Export");
    let _ = writeln!(out, "o {}", name.replace(' ', "_"));
    for v in &mesh.vertices {
        let p = transform_point(*v, t);
        let _ = writeln!(out, "v {:.6} {:.6} {:.6}", p.x, p.y, p.z);
    }
    for [a, b, c] in &mesh.faces {
        let _ = writeln!(out, "f {} {} {}", a + 1, b + 1, c + 1);
    }
    out
}

pub fn generate_cube_obj(name: &str, t: Transform3D) -> String {
    generate_shape_obj(name, Shape3D::Cube, t)
}

pub fn generate_shape_gltf(name: &str, shape: Shape3D, t: Transform3D) -> String {
    let mesh = build_mesh(if shape == Shape3D::None { Shape3D::Cube } else { shape });
    let mut bin = Vec::<u8>::with_capacity(mesh.vertices.len() * 12 + mesh.faces.len() * 6);
    let mut min_v = [f32::MAX; 3];
    let mut max_v = [f32::MIN; 3];

    for v in &mesh.vertices {
        let p = transform_point(*v, t);
        let arr = [p.x, p.y, p.z];
        for i in 0..3 {
            min_v[i] = min_v[i].min(arr[i]);
            max_v[i] = max_v[i].max(arr[i]);
            bin.extend_from_slice(&arr[i].to_le_bytes());
        }
    }
    let pos_byte_len = mesh.vertices.len() * 12;
    for [a, b, c] in &mesh.faces {
        for idx in [*a as u16, *b as u16, *c as u16] {
            bin.extend_from_slice(&idx.to_le_bytes());
        }
    }
    let idx_byte_len = mesh.faces.len() * 6;
    let b64 = encode_base64(&bin);

    format!(
        "{{\n  \"asset\": {{\"version\": \"2.0\", \"generator\": \"ClipAnim Studio Rust Core\"}},\n  \"scene\": 0,\n  \"scenes\": [{{\"nodes\": [0]}}],\n  \"nodes\": [{{\"mesh\": 0, \"name\": \"{}\"}}],\n  \"meshes\": [{{\"primitives\": [{{\"attributes\": {{\"POSITION\": 0}}, \"indices\": 1}}]}}],\n  \"buffers\": [{{\"uri\": \"data:application/octet-stream;base64,{}\", \"byteLength\": {}}}],\n  \"bufferViews\": [\n    {{\"buffer\": 0, \"byteOffset\": 0, \"byteLength\": {}, \"target\": 34962}},\n    {{\"buffer\": 0, \"byteOffset\": {}, \"byteLength\": {}, \"target\": 34963}}\n  ],\n  \"accessors\": [\n    {{\"bufferView\": 0, \"componentType\": 5126, \"count\": {}, \"type\": \"VEC3\", \"min\": [{:.5}, {:.5}, {:.5}], \"max\": [{:.5}, {:.5}, {:.5}]}},\n    {{\"bufferView\": 1, \"componentType\": 5123, \"count\": {}, \"type\": \"SCALAR\"}}\n  ]\n}}\n",
        name.replace('"', ""),
        b64,
        bin.len(),
        pos_byte_len,
        pos_byte_len,
        idx_byte_len,
        mesh.vertices.len(),
        min_v[0], min_v[1], min_v[2],
        max_v[0], max_v[1], max_v[2],
        mesh.faces.len() * 3
    )
}

pub fn generate_wav_bytes(duration_secs: f32, volume: f32) -> Vec<u8> {
    let sample_rate = 22050u32;
    let num_samples = ((duration_secs.clamp(1.0, 30.0)) * sample_rate as f32) as usize;
    let data_bytes = (num_samples * 2) as u32;
    let mut out = Vec::with_capacity(44 + data_bytes as usize);
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&(36 + data_bytes).to_le_bytes());
    out.extend_from_slice(b"WAVE");
    out.extend_from_slice(b"fmt ");
    out.extend_from_slice(&16u32.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&sample_rate.to_le_bytes());
    out.extend_from_slice(&(sample_rate * 2).to_le_bytes());
    out.extend_from_slice(&2u16.to_le_bytes());
    out.extend_from_slice(&16u16.to_le_bytes());
    out.extend_from_slice(b"data");
    out.extend_from_slice(&data_bytes.to_le_bytes());

    let chords = [220.0f32, 277.18, 329.63, 440.0];
    let vol = volume.clamp(0.05, 1.0);
    for i in 0..num_samples {
        let t = i as f32 / sample_rate as f32;
        let note_idx = ((t * 1.5) as usize) % chords.len();
        let f = chords[note_idx];
        let env = (1.0 - (t * 1.5).fract() * 0.65).clamp(0.1, 1.0);
        let wave = ((2.0 * PI * f * t).sin() * 0.6 + (2.0 * PI * (f * 0.5) * t).sin() * 0.4)
            * env
            * vol;
        let sample = (wave.clamp(-1.0, 1.0) * i16::MAX as f32) as i16;
        out.extend_from_slice(&sample.to_le_bytes());
    }
    out
}

pub fn generate_bmp_bytes(width: usize, height: usize, rgb_pixels: &[[u8; 3]]) -> Vec<u8> {
    let row_stride = (width * 3 + 3) & !3;
    let img_size = row_stride * height;
    let file_size = 54 + img_size;
    let mut out = vec![0u8; file_size];
    out[0..2].copy_from_slice(b"BM");
    out[2..6].copy_from_slice(&(file_size as u32).to_le_bytes());
    out[10..14].copy_from_slice(&54u32.to_le_bytes());
    out[14..18].copy_from_slice(&40u32.to_le_bytes());
    out[18..22].copy_from_slice(&(width as i32).to_le_bytes());
    out[22..26].copy_from_slice(&(height as i32).to_le_bytes());
    out[26..28].copy_from_slice(&1u16.to_le_bytes());
    out[28..30].copy_from_slice(&24u16.to_le_bytes());
    out[34..38].copy_from_slice(&(img_size as u32).to_le_bytes());

    for y in 0..height {
        let src_row = height - 1 - y;
        let row_offset = 54 + y * row_stride;
        for x in 0..width {
            let px = rgb_pixels[src_row * width + x];
            let p = row_offset + x * 3;
            out[p] = px[2];
            out[p + 1] = px[1];
            out[p + 2] = px[0];
        }
    }
    out
}

fn encode_base64(input: &[u8]) -> String {
    const TABLE: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity(input.len().div_ceil(3) * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as usize;
        let b1 = if chunk.len() > 1 { chunk[1] as usize } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as usize } else { 0 };
        out.push(TABLE[(b0 >> 2) & 0x3F] as char);
        out.push(TABLE[((b0 & 0x3) << 4) | (b1 >> 4)] as char);
        out.push(if chunk.len() > 1 {
            TABLE[((b1 & 0xF) << 2) | (b2 >> 6)] as char
        } else {
            '='
        });
        out.push(if chunk.len() > 2 {
            TABLE[b2 & 0x3F] as char
        } else {
            '='
        });
    }
    out
}

#[cfg(target_os = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::jstring;
    use jni::JNIEnv;

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_RustNativeBridge_engineVersion<'local>(
        env: JNIEnv<'local>,
        _class: JClass<'local>,
    ) -> jstring {
        env.new_string("clipanim-core 0.2.0 (Rust)")
            .expect("Failed to create jstring")
            .into_raw()
    }

    #[no_mangle]
    pub extern "system" fn Java_com_example_engine_RustNativeBridge_exportCubeObj<'local>(
        mut env: JNIEnv<'local>,
        _class: JClass<'local>,
        name: JString<'local>,
        x: f32,
        y: f32,
        rot_y: f32,
        scale: f32,
    ) -> jstring {
        let obj_name: String = env
            .get_string(&name)
            .map(|s| s.into())
            .unwrap_or_else(|_| "Cubo3D".to_string());
        let obj = generate_cube_obj(
            &obj_name,
            Transform3D {
                x,
                y,
                rot_y_deg: rot_y,
                scale,
                ..Default::default()
            },
        );
        env.new_string(obj)
            .expect("Failed to allocate OBJ jstring")
            .into_raw()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_obj_and_gltf_export() {
        let obj = generate_shape_obj("HeroRig", Shape3D::Character, Transform3D::default());
        assert!(obj.contains("o HeroRig"));
        assert!(obj.contains("v "));
        assert!(obj.contains("f "));

        let gltf = generate_shape_gltf("HeroRig", Shape3D::Torus, Transform3D::default());
        assert!(gltf.contains("\"version\": \"2.0\""));
        assert!(gltf.contains("data:application/octet-stream;base64,"));
    }

    #[test]
    fn test_wav_and_bmp_headers() {
        let wav = generate_wav_bytes(2.0, 0.8);
        assert_eq!(&wav[0..4], b"RIFF");
        assert_eq!(&wav[8..12], b"WAVE");

        let bmp = generate_bmp_bytes(4, 4, &[[10, 20, 30]; 16]);
        assert_eq!(&bmp[0..2], b"BM");
    }
}

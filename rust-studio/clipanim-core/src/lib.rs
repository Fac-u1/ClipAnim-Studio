use std::fmt::Write as _;

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Shape3D {
    Cube,
    Sphere,
    Cylinder,
    Cone,
    Torus,
    Character,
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

pub fn generate_cube_obj(name: &str, t: Transform3D) -> String {
    let hs = 0.55 * t.scale;
    let corners = [
        (-hs, -hs, hs),
        (hs, -hs, hs),
        (hs, hs, hs),
        (-hs, hs, hs),
        (-hs, -hs, -hs),
        (hs, -hs, -hs),
        (hs, hs, -hs),
        (-hs, hs, -hs),
    ];
    let ry = t.rot_y_deg.to_radians();
    let (sy, cy) = ry.sin_cos();

    let mut out = String::new();
    let _ = writeln!(out, "# ClipAnim Studio Rust Core OBJ");
    let _ = writeln!(out, "o {name}");
    for (vx, vy, vz) in corners {
        let rx = vx * cy + vz * sy + t.x;
        let rz = -vx * sy + vz * cy + t.z;
        let _ = writeln!(out, "v {:.6} {:.6} {:.6}", rx, vy + t.y, rz);
    }
    let faces = [
        (1, 2, 3), (1, 3, 4),
        (6, 5, 8), (6, 8, 7),
        (2, 6, 7), (2, 7, 3),
        (5, 1, 4), (5, 4, 8),
        (4, 3, 7), (4, 7, 8),
        (5, 6, 2), (5, 2, 1),
    ];
    for (a, b, c) in faces {
        let _ = writeln!(out, "f {a} {b} {c}");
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
        env.new_string("clipanim-core 0.1.0 (Rust)")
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
    fn test_obj_export_contains_vertices_and_faces() {
        let obj = generate_cube_obj("TestCube", Transform3D::default());
        assert!(obj.contains("o TestCube"));
        assert!(obj.contains("v "));
        assert!(obj.contains("f 1 2 3"));
    }
}

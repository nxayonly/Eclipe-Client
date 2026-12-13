use std::{env, path::Path};

const CLIENT_ID: &str = "ECLIPE_MICROSOFT_CLIENT_ID";

fn main() {
    println!("cargo:rerun-if-env-changed={CLIENT_ID}");
    let project_env = Path::new("../.env");
    println!("cargo:rerun-if-changed={}", project_env.display());
    let client_id = env::var(CLIENT_ID)
        .ok()
        .filter(|id| !id.trim().is_empty())
        .or_else(|| project_client_id(project_env));
    if let Some(client_id) = client_id {
        let id = uuid::Uuid::parse_str(client_id.trim())
            .ok()
            .filter(|id| !id.is_nil())
            .expect(
                "ECLIPE_MICROSOFT_CLIENT_ID must be a nonzero Microsoft application (client) ID.",
            );
        println!("cargo:rustc-env=ECLIPE_BUILD_MICROSOFT_CLIENT_ID={id}");
    }
    tauri_build::build();
}

fn project_client_id(path: &Path) -> Option<String> {
    if !path.is_file() {
        return None;
    }
    let entries = dotenvy::from_path_iter(path).expect("Could not open the project .env file.");
    for entry in entries {
        let Ok((key, value)) = entry else {
            panic!("The project .env file contains an invalid entry.");
        };
        if key == CLIENT_ID && !value.trim().is_empty() {
            return Some(value);
        }
    }
    None
}

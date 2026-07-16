//! Minecraft JVM process launcher.
//!
//! Builds the JVM command line, spawns the child process, streams
//! stdout/stderr via a callback, and manages the process lifecycle.

use crate::domain::account::Account;
use crate::domain::instance::GameInstance;
use crate::domain::mod_loader::InstallResult;
use crate::domain::process::LaunchResult;
use crate::domain::version::VersionMeta;
use crate::error::{BackendError, BackendResult};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::process::Child;
use tokio::sync::Mutex;
use tracing::info;

/// Manages the Minecraft game process lifecycle.
pub struct ProcessLauncher {
    child: Arc<Mutex<Option<Child>>>,
}

impl ProcessLauncher {
    pub fn new() -> Self {
        Self { child: Arc::new(Mutex::new(None)) }
    }

    /// Launch Minecraft as a child process with full JVM command.
    pub async fn launch(
        &self,
        instance: &GameInstance,
        version_meta: &VersionMeta,
        account: &Account,
        minecraft_dir: &Path,
        loader_result: Option<&InstallResult>,
        on_log: impl Fn(&str) + Send + Sync + 'static,
    ) -> BackendResult<LaunchResult> {
        let cmd = self.build_command(instance, version_meta, account, minecraft_dir, loader_result);
        info!("Launching Minecraft: {} ...", cmd.join(" "));

        let mut child = tokio::process::Command::new(&cmd[0])
            .args(&cmd[1..])
            .current_dir(minecraft_dir)
            .stdout(std::process::Stdio::piped())
            .stderr(std::process::Stdio::piped())
            .kill_on_drop(true)
            .spawn()
            .map_err(|e| BackendError::Process(format!("Spawn failed: {}", e)))?;

        let pid = child.id().unwrap_or(0);
        info!("Minecraft launched (PID={})", pid);

        let on_log = Arc::new(on_log);

        if let Some(stdout) = child.stdout.take() {
            let reader = BufReader::new(stdout);
            let mut lines = reader.lines();
            let log = Arc::clone(&on_log);
            tokio::spawn(async move {
                while let Ok(Some(line)) = lines.next_line().await { log(&line); }
            });
        }
        if let Some(stderr) = child.stderr.take() {
            let reader = BufReader::new(stderr);
            let mut lines = reader.lines();
            let log = Arc::clone(&on_log);
            tokio::spawn(async move {
                while let Ok(Some(line)) = lines.next_line().await { log(&line); }
            });
        }

        *self.child.lock().await = Some(child);
        Ok(LaunchResult { pid, java_command: cmd })
    }

    // =============================================================
    //  Build JVM command
    // =============================================================

    fn build_command(
        &self,
        inst: &GameInstance,
        meta: &VersionMeta,
        account: &Account,
        mc_dir: &Path,
        loader: Option<&InstallResult>,
    ) -> Vec<String> {
        let mut cmd = Vec::new();

        // 1. Java executable
        let java_exe = inst.java_path.as_ref()
            .map(|p| {
                let path = PathBuf::from(p).join("bin");
                let name = if cfg!(target_os = "windows") { "java.exe" } else { "java" };
                path.join(name).to_string_lossy().to_string()
            })
            .unwrap_or_else(|| "java".into());
        cmd.push(java_exe);

        // 2. JVM args
        let ram_mb = if inst.ram_mb > 0 { inst.ram_mb } else { 4096 };
        cmd.push(format!("-Xms{}m", (ram_mb / 2).min(1024)));
        cmd.push(format!("-Xmx{}m", ram_mb));
        cmd.push("-XX:+UnlockExperimentalVMOptions".into());
        cmd.push("-XX:+UseG1GC".into());
        cmd.push("-XX:G1NewSizePercent=20".into());
        cmd.push("-XX:G1ReservePercent=20".into());
        cmd.push("-XX:MaxGCPauseMillis=50".into());
        cmd.push("-XX:G1HeapRegionSize=16M".into());
        cmd.push("-Dfml.ignoreInvalidMinecraftCertificates=true".into());
        cmd.push("-Dfml.ignorePatchDiscrepancies=true".into());

        let natives_dir = mc_dir.join("versions").join(&inst.minecraft_version).join("natives");
        cmd.push(format!("-Djava.library.path={}", natives_dir.to_string_lossy()));

        if let Some(ref jvm) = inst.jvm_args { cmd.push(jvm.clone()); }

        // 3. Classpath
        cmd.push("-cp".into());
        let mut cp: Vec<String> = Vec::new();
        let client_jar = mc_dir.join("versions").join(&inst.minecraft_version).join(format!("{}.jar", inst.minecraft_version));
        if client_jar.exists() { cp.push(client_jar.to_string_lossy().to_string()); }

        for lib in crate::infrastructure::http::MojangApiClient::regular_libraries(meta) {
            if let Some(p) = lib.artifact_path() {
                let lp = mc_dir.join("libraries").join(p);
                if lp.exists() { cp.push(lp.to_string_lossy().to_string()); }
            }
        }
        if let Some(l) = loader {
            for lib in &l.libraries {
                let lp = mc_dir.join("libraries").join(&lib.path);
                if lp.exists() { cp.push(lp.to_string_lossy().to_string()); }
            }
        }
        cp.push(natives_dir.to_string_lossy().to_string());

        let sep = if cfg!(target_os = "windows") { ";" } else { ":" };
        cmd.push(cp.join(sep));

        // 4. Main class
        let main_class = loader.map(|l| l.main_class.clone())
            .unwrap_or_else(|| meta.main_class.clone().unwrap_or_else(|| "net.minecraft.client.main.Main".into()));
        cmd.push(main_class);

        // 5. Game args
        cmd.push("--username".into()); cmd.push(account.username.clone());
        cmd.push("--uuid".into()); cmd.push(account.uuid.clone());
        cmd.push("--accessToken".into()); cmd.push(account.access_token.clone().unwrap_or_else(|| "0".into()));
        cmd.push("--userType".into()); cmd.push(if account.account_type == crate::domain::account::AccountType::Microsoft { "msa" } else { "mojang" }.into());
        cmd.push("--version".into()); cmd.push(inst.minecraft_version.clone());
        cmd.push("--gameDir".into()); cmd.push(mc_dir.to_string_lossy().to_string());
        cmd.push("--assetsDir".into()); cmd.push(mc_dir.join("assets").to_string_lossy().to_string());
        let asset_index = meta.asset_index.as_ref().map(|a| a.id.clone()).unwrap_or_else(|| "legacy".into());
        cmd.push("--assetIndex".into()); cmd.push(asset_index);
        cmd.push("--versionType".into()); cmd.push("release".into());
        cmd.push("--width".into()); cmd.push(inst.window_width.to_string());
        cmd.push("--height".into()); cmd.push(inst.window_height.to_string());

        if let Some(ref server) = inst.server_address {
            let parts: Vec<&str> = server.split(':').collect();
            cmd.push("--server".into()); cmd.push(parts[0].to_string());
            cmd.push("--port".into()); cmd.push(parts.get(1).unwrap_or(&"25565").to_string());
        }

        cmd
    }

    // =============================================================
    //  Process management
    // =============================================================

    pub async fn wait_for_exit(&self) -> BackendResult<i32> {
        let mut child_lock = self.child.lock().await;
        if let Some(ref mut child) = *child_lock {
            let status = child.wait().await.map_err(|e| BackendError::Process(format!("Wait failed: {}", e)))?;
            let code = status.code().unwrap_or(-1);
            info!("Minecraft exited with code {}", code);
            Ok(code)
        } else {
            Err(BackendError::Process("No process running".into()))
        }
    }

    pub async fn kill(&self) -> BackendResult<()> {
        let mut child_lock = self.child.lock().await;
        if let Some(ref mut child) = *child_lock {
            child.kill().await.map_err(|e| BackendError::Process(format!("Kill failed: {}", e)))?;
            info!("Minecraft process killed");
        }
        Ok(())
    }

    pub async fn is_running(&self) -> bool {
        let mut child_lock = self.child.lock().await;
        child_lock.as_mut().map(|c| c.try_wait().ok().flatten().is_none()).unwrap_or(false)
    }
}

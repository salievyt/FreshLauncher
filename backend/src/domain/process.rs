//! Process domain models — pure data for game launch results.

/// The outcome of launching the Minecraft process.
#[derive(Debug, Clone)]
pub struct LaunchResult {
    pub pid: u32,
    pub java_command: Vec<String>,
}

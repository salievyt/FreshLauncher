//! File downloader with SHA1 verification and parallel transfers.

mod download_manager;
pub use download_manager::{DownloadManager, ProgressCallback};

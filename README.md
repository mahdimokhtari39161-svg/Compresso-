# Compresso

**Make Files Smaller!** — Android file compression app with a bright, simple Persian-friendly interface.

## Current implementation
- Android share receiver for single and multiple incoming files.
- Multi-file picker and per-file before/after size reporting.
- Image recompression for JPG/JPEG, PNG, WebP and BMP, with quality and maximum-dimension controls.
- PDF re-save/optimization attempt using PDFBox Android; the original is retained when the output is not smaller.
- Audio/video re-encoding through AndroidX Media3 Transformer; actual savings depend on source codec, device encoders and content.
- ZIP packaging for multiple processed files and Android share-sheet export.
- Local processing; no account or upload server.

## Build
Requires JDK 17 and Android SDK platform 35.

```bash
gradle assembleDebug
```

The GitHub Actions workflow builds a debug APK on pushes to `main` and manual workflow dispatch. Download it from the workflow run's Artifacts section.

## Important limitations
Compression is format- and content-dependent. Already-compressed JPEG/MP4/MP3/ZIP files may not become smaller; Compresso keeps the original when a transcoded output is not smaller. PDF re-saving does not guarantee image downsampling or a smaller PDF. Unsupported document formats are copied unchanged and can be included in a ZIP. The first release is a working foundation; advanced per-codec bitrate/resolution controls, batch cancellation, progress percentages and deeper PDF image optimization remain planned.

## License
No license has been selected yet.

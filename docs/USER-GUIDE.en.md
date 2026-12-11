# GO Ultra Editline — User Guide

**Android · version 1.0.2**

GO Ultra Editline edits video, photos, and audio on your phone. With an Insta360 GO Ultra connected, it also controls shooting, shows the live view, and reads files from the camera card. Editing requires no account. Speech recognition runs on the phone after you download a Whisper model.

This guide uses English interface labels. Available controls depend on the screen, selected media, shooting mode, and connection.

## Contents

- [Getting started](#start)
- [Files and playback](#files)
- [Pieces, colour, crop, and saving a source file](#source)
- [Projects and timeline](#projects)
- [Sound, music, and voiceover](#sound)
- [Tempo, metronome, and drops](#tempo)
- [Text, titles, and automatic captions](#text)
- [Overlays, masks, and split screen](#composite)
- [Multicam](#multicam)
- [Automatic montage](#montage)
- [Project export](#export)
- [Connecting and shooting with the camera](#camera)
- [App settings](#settings)
- [Workflows](#workflows)
- [Frequently asked questions](#faq)

<a id="start"></a>
## Getting started

| Task | Where to go |
|---|---|
| Edit without a camera | Choose **Continue as an editor** in setup. Open **Files → Add from the phone** or **Projects → New project**. You can connect the camera later from Settings. |
| Connect an Insta360 GO Ultra | Turn on the camera near the phone and select **Find camera** in setup. Grant the requested access, accept Android pairing, and confirm the connection on the camera. Join camera Wi-Fi to view or download files. |
| Create a project from recordings | In **Files**, hold a tile, select the recordings, then choose **More → Add to project**. |
| Edit a concert from several cameras | Create a project, open **Multicam → New group**, then assign camera numbers and choose the reference sound. |
| Save the result | **Save** in a file viewer applies to the open file. The save icon in a project exports the edit or its work range. |

Camera mode exposes the **Camera** tab. Reading the card requires camera Wi-Fi. Files imported from the phone, and originals already downloaded, remain available after disconnecting. A project may display cached thumbnails even when the camera original is unavailable. Full playback and export can require reconnecting or downloading the original. Media permissions help Editline find copies on the phone. The microphone permission is used for voiceover.

<a id="files"></a>
## Files and playback

### Library

Files are grouped by date. Tap a tile to open it, or hold it to start selecting. In selection mode, tap to toggle a tile and press **×** or **Clear selection** to leave selection mode. Tile badges distinguish favourites, downloaded files, imported files, colour edits, project membership, selection, and camera or phone storage.

| Control | What it does |
|---|---|
| **Add from the phone** | Opens the system picker and adds links to files in the library. Your originals stay in their folders. |
| **Refresh** | Reads the file list again, including the camera when connected. |
| **All**, **Photos**, **Videos**, **Audio** | Show all media or one type. Numbers indicate the available count. |
| **Camera** | Shows files on the connected camera card, including ones already downloaded. |
| **♥**, **Added**, **Own colour**, **Saved** | Show favourites, manually added files, files with colour adjustments, or saved camera copies. |
| **Projects** filter | Shows files used in the selected project. **Open project** returns to the edit. The project's folder button opens the corresponding filter. **All** clears it. |
| **Select new** | Selects available camera recordings that have not been downloaded yet. |

### Actions for selected files

| Action | Result |
|---|---|
| **Add to project** | Choose a project or create one. Available placement options include **To the start**, **To the end**, **By date**, and **Multicam** for video. |
| **Share** | Opens Android sharing for available local files. |
| **Download** | Copies camera originals to the phone gallery. For existing copies choose **Skip** or **Overwrite**. |
| **Save the selected videos** | Processes videos in order. Choose whole videos or marked pieces, original or adjusted colour, and whether to keep sound. Videos without pieces are skipped in marked-only mode. Existing names receive a suffix. |
| **Paste the colour into the selected videos** | Applies the colour settings previously copied in a viewer. |
| **Remove from app list** | Forgets manually added links. Original files stay in their phone folders. |
| **Delete from camera** | After confirmation, deletes files from the card. Copies already in the phone gallery stay. Editline cannot restore the removed originals. |
| **Stop** | Stops a download or a save operation. Ordinary original downloads can resume when started again. |

Select files from either the phone or the camera at one time. Clear the selection before changing sources. Grey actions in **More** are unavailable for the current selection.

### File viewer

- **Play / Pause**, the scrubber, and the time display control video and audio. Tap a video to reveal its controls. Pinch to zoom and drag to pan. A vertical swipe on video or photos browses files.
- **Full screen** fits playback to the video's orientation. **Close** returns to the list.
- **Favourite** toggles the heart. **Details** shows available information such as dimensions, frame rate, bitrate, duration, or EXIF. **Share** opens Android sharing. **Open in another app** passes a local file to a compatible app.
- **Highlights only** plays the marked pieces. Tap a piece thumbnail to jump to it. **Highlights / Edit pieces** edits the pieces. **Trim** starts a single start-to-end trim. When pieces already exist, you can keep them or start a fresh trim.
- **Colour** opens adjustments. **Save** makes a result or copy. **Download** retrieves the camera original. **From the camera · low quality** refers to lightweight playback; camera downloads and exports use the original.
- For a **Live photo**, **Replay** plays the motion, **Choose cover** opens the frame picker, and **Set as cover** saves its chosen image. **Restore original photo** is available if the original image can be recovered. Some older copies need the camera for restoration. Other galleries vary in their support for motion. **With my colour** saves a separate JPEG without the motion clip.

<a id="source"></a>
## Pieces, colour, crop, and saving a source file

### Piece editor

The video is above an external play button and scrubber. Yellow ranges show the full spans of marked pieces. Drag the filmstrip past the playhead, pinch to zoom, tap to select a piece, and drag the selected piece's handles to change its edges. Navigation buttons jump to the beginning or end of the file, or to the previous or next piece boundary.

| Control | Effect |
|---|---|
| **Split** | Divides the selected piece at the playhead when both resulting pieces are long enough. |
| **+ Piece** | Adds a piece around the playhead if there is space. |
| **Start here** | In a gap, extends the next piece's start to the playhead. To shorten a piece from inside it, use its handle. |
| **End here** | In a gap, extends the previous piece's end to the playhead. |
| **Delete** | Removes the selected piece after confirmation. |
| **As on camera** | Restores pieces from the camera's marks when those marks are available. |
| **Done** | Finishes editing. **Edits only in this montage** indicates a local project-clip edit. |

A keyframe can be decoded without previous frames. When video is copied without re-encoding, the start of a piece can move back to the preceding keyframe. Use a re-encoded export for exact cuts.

### File colour and crop

The **Light & colour** and **Look** tabs group adjustments. Photos and Live photos support the main picture adjustments, with no I-Log conversion. This editor does not provide a colour-processed RAW export.

| Control | Effect |
|---|---|
| **I-Log → Rec.709**, **LUT strength** | Converts detected I-Log material and controls how strongly the conversion is applied. |
| **Exposure** | Changes the overall light level from −2 to +2 EV. |
| **Highlights**, **Shadows** | Adjust bright and dark areas independently. |
| **Saturation** | Controls colour intensity. 0% gives monochrome and 100% leaves saturation at its original level before other adjustments. |
| **Sharpness**, **Radius** | Enhance edges and set the width of the sharpening. A small radius suits fine detail. |
| **Clipping and crushed blacks** | Marks blown highlights in red and crushed shadows in blue in the preview. |
| **Look**, **Strength** | Choose a film-style preset and its strength. Private Ryan uses muted colour and contrast, O Brother uses dry yellow-green tones, Amélie uses warm gold, and The Revenant uses a muted cool palette. **None** removes the preset. |
| **Film**, **Cool ↔ warm**, **Even skin** | Adjust the print-like contrast and colour, shift the colour temperature, or even out skin tones. |
| **Grain**, **Halation** | Add film texture or a glow around bright areas. |
| **Copy colour / Paste colour** | Transfers adjustments to another file. |
| **Before / after**, **Reset**, **Done** | Compare the picture, reset the adjustments, or finish editing. |
| **Crop** | Selects the visible source area. Choose an aspect ratio, pinch to zoom and drag to position. **Original** restores the source aspect ratio, **Reset** clears the local crop, **Save** applies it. |

Colour and crop settings are stored for the file. A project shot can have its own crop. The crop dimensions and upscale warning tell you when the selected source area is smaller than the output. **1:1 with output** marks a scale that does not require enlargement.

### Saving an individual file

| Option | Result |
|---|---|
| **Whole video / Marked pieces only** | Saves the whole video or joins the marked pieces. |
| **As shot** | For compatible material, copies video without re-encoding. Fast cuts start at keyframes. |
| **With my colour / Apply crop** | Renders the selected processing into the copy. Colour-processed pieces use exact marks and a short audio crossfade at joins. |
| **Sound** | Keeps or removes the audio in the copy. |
| **Download the original, then save** | Makes a complete local copy first. Useful for weak connections or later editing. |
| **Straight from the camera** | Reads camera data as needed. Keep the camera Wi-Fi connected through the operation. |
| **Replace / Save separately** | Replaces the gallery copy with a matching name or creates an additional file. |

<a id="projects"></a>
## Projects and timeline

### Project list and menu

- **New project → Create** opens an empty edit. Its prompt links to **Files**. The **+** card at the end of the clip strip also adds media.
- The **project pencil** opens **Rename**, **Project settings**, and **Edit variants**. A new variant starts from the open edit, uses the same originals, and keeps its own changes. **Main edit** takes you back to the original assembly.
- **Delete project** removes the edit and its variants after confirmation. Deleting a single variant leaves the main edit. Original media remains in the library.
- The **folder** opens this project's source files. The **save icon** opens export. **Done** inside a multicam group returns to the root project.

| Project setting | Meaning |
|---|---|
| **Aspect ratio** | **As shot** uses the first source. You can set 16:9, 9:16, 1:1, 4:3, or 3:4. |
| **Resolution** | **As shot** follows the first source. Fixed choices specify 480, 720, 1080, 1440, or 2160 px on the short side. The aspect ratio determines the long side. |
| **Output quality** | **Based on source**, **Low**, **Standard**, and **High** control the target bitrate when encoding. Higher quality generally increases the file size. |
| **Clip fitting** | **Fit entire image** keeps the full source with background space as needed. **Fill frame** enlarges the source to the edges and crops the excess. |
| **Project background** | Colour in gaps and around fitted footage. It can also be the base for split-screen animation. Choose a swatch or adjust the **R**, **G**, and **B** channels. |
| **Watermark on export** | Controls the translucent Editline watermark in re-encoded exports. |

### Playback and clip controls

| Control | Action |
|---|---|
| **Play / Pause**, scrubber | Play from the current position and move the playhead. |
| **In / Out** | Mark the work range at the playhead. **×** clears it. The project keeps the marks. |
| **Play from start** | Plays from the work-range start, or the last playback start when no range is set. |
| **Loop** | Repeats the work range, or the whole project without a range. With a range and the playhead outside it, Play starts inside the range. |
| **Framing / Crop** | Sets the position or crop of the current clip or shot. **Use project settings** inherits fitting. The local fit and fill options override it. **Reset** in framing centres the position and **Done** saves. The layout icon opens the active split screen. |
| **Clip card** | Tap to select and move the playhead. Hold to reorder. A photo's duration label opens its display length when available. |
| **Clip pencil / ×** | Opens the source pieces, multicam edit, or solid clip settings. × removes the clip from the project after confirmation. |
| **+ after the cards** | Adds media, a solid clip, or an ending. A solid clip has a colour and duration. For an ending, choose the Editline card or your own video. A standard ending may be offered on the first export and can be added manually after removal. |

Tap the timeline to position the playhead and select an item. Swipe horizontally to scroll time, pinch horizontally to zoom time, and pinch vertically to change track height. The timeline scrolls vertically within its own area. Swipe toolbars sideways to reveal additional controls.

The top lane shows the video. Multicam shows thumbnails, angle numbers, cutaways, and gaps. Badges identify split screen, overlays, and possible softness from enlargement. A cyan outline marks the selected shot inside a group. The tracks below show audio and text. Inside a group you also see angle tracks and the cutaway library.

**History** lists applied and undone edits. **Undo** backs out a change and **Redo** reapplies it. Automatic montage also offers a dedicated way to restore its original clip sequence.

<a id="sound"></a>
## Sound, music, and voiceover

### Adding and editing audio

Use **Sound → Add files** and search in **Choose a track**. Preview with **Play / Pause**, then choose **Add to project**. You can add several tracks and voiceover takes. Tap a waveform to select the clip and move the playhead. Hold it to move it in time or to another row. Select it to reveal trim handles. The group's reference audio follows it in the root timeline. Trim the reference from inside the group.

Beats can snap gently when you drag one track near another. Zoom in to make a smaller adjustment. Free edges fade in and out. With automatically assigned rows, short overlaps up to five seconds can become crossfades and longer overlaps can be beds. If you explicitly overlap two clips on one row, a crossfade is created by default. **+** enables it at a compatible overlap and **−** disables it. The curves show which clip fades in or out. Overlaps on different rows can play as independent layers.

### Sound mixer

| Control | Effect |
|---|---|
| **Selected clip** | Level of the selected audio clip or the audio of the selected video overlay. |
| **All audio clips** | Overall level of audio tracks, including music and multicam reference audio. |
| **Video source audio** | Overall level of the sound attached to the video clips. |
| **Metronome** | Level of the preview click. The click is not included in the exported audio. |
| **Remove track** | Removes the selected audio clip from the project after confirmation. |

### Voiceover

Open **Voiceover** in the root project. Choose a **Microphone**. Android lists available inputs such as the built-in mic, a wired headset, USB, or Bluetooth. **System default** lets Android choose. **Test microphone** checks the signal on the meter. **Microphone level** changes the input gain. **Project sound while recording** sets monitoring and can mute it fully. **Start playback automatically** starts the project when recording starts. With that off, start playback yourself. **Start recording / Stop** begin or finish the take. The preview meter shows input level and the take is added to the audio track.

<a id="tempo"></a>
## Tempo, metronome, and drops

### Tempo

**Tempo** works on the active audio clip and shows BPM at the current position. Beat lines are hidden at distant zoom levels to keep the waveform readable. The metronome follows the audio clock and beat markers.

| Control | Effect |
|---|---|
| **Quick analysis / Deep analysis** | Build the beat grid for the file. Deep analysis pays more attention to pulse changes and ambiguous passages. |
| **Make tempo constant** | Creates a uniform grid at the entered BPM, using the chosen position as its reference. |
| **Tap**, **− / +**, **×2 / ÷2** | Tap a tempo, adjust by 0.1 BPM, double it, or halve it. Some controls require a constant grid without manual anchors. |
| **← / →** | Shift the beat grid by 5 ms without changing the source audio. |
| **Downbeat here** | Places a manual grid anchor at the playhead. |
| **Tempo change here** | Starts a section at a new BPM. Enter a value or tap a tempo while listening to the local preview. |
| **Play from here / Stop** | Plays from the selected position in the tempo dialog and returns to it for another listen. |
| **Manual anchors** and **Delete tempo anchor** | List anchors in source time. Delete an anchor here or from its timeline editor. Removing the last anchor restores the underlying analysis grid. |
| **−10 / −1 / +1 / +10** | Move the selected anchor by milliseconds. Tap its BPM to edit it. |
| **Metronome** | Toggles the click. Adjust its level in **Sound**. |

### Drops

A drop is a detected or manually placed musical or speech accent. The primary drop appears as a diamond. Tap a marker to select it and open its editor. Drag a selected marker to reposition it. Arrows jump to nearby drops and **±10 ms** edits their positions precisely.

The **⋮** menu offers **Add drop**, **Snap to beat**, **Set as main drop**, **Delete**, **Delete all drops**, and **Reanalyse track**. Reanalysis replaces the drop markers for the file.

| Method | What it looks for |
|---|---|
| **Auto** | Chooses from pulse, changes in the sound, and pauses. |
| **Structure** | Changes in harmony and arrangement, including quiet or dense mixes. |
| **Rhythm** | Accents related to nearby beats. |
| **Dynamics** | Rises in level that last longer than one hit. |
| **Speech** | Phrase starts after pauses. |

A drop can influence a cut, cutaway, or accent angle. The same continuous angle may stay on screen. Drop markers do not add flashes or other visual effects automatically.

<a id="text"></a>
## Text, titles, and automatic captions

| Control | Action |
|---|---|
| **+ Subtitle** | Adds a manual caption at the playhead. |
| **+ Title** | Adds a separate text object. **Opening title**, **Nameplate**, and **Chapter** set an appearance and starting position. |
| **Auto captions** | Opens source, language, model, and style choices. |
| **Auto from selection** | Recognises speech from the selected source over its section in the edit. |
| **Edit title / Edit subtitle** | Opens the selected object's text and appearance. |
| **Delete all captions** | After confirmation, removes manual and automatic subtitles in the current scope. From the root that includes all groups; inside a group it affects only that group. Titles have their own delete action. |

**Size** scales the text and **Bold** changes the weight. Fonts shown with samples include Manrope, Rubik, Oswald, Playfair, system, serif, and monospace. **Style** opens presets. **Text colour**, **Background**, and **No background** adjust colours. **Style all titles / Style all subtitles** applies appearance to items of the same kind when you save, keeping their position. **Same height for all subtitles** separately aligns caption height. **Save** is available once the text contains something. **Cancel** closes the edit and **Delete** asks for confirmation.

| Preset | Appearance |
|---|---|
| **Classic**, **Netflix** | The basic subtitle style or a compact subtitle on a translucent dark background. |
| **YouTube**, **Outlined** | Text without a plate. Outlined adds a visible outline. |
| **Bold Yellow**, **TikTok** | Bold outlined yellow letters or large high-contrast type nearer the centre. |
| **Opening title**, **Nameplate**, **Chapter** | A large title near the centre, a nameplate at lower left, or a chapter label higher in the frame. |

Drag text vertically in the preview to change its height. Titles and captions keep their own positions. On the text lane, hold to move, use the handles to trim, and tap elsewhere to deselect. Adjacent edges can snap and overlapping elements appear on different levels.

### Automatic recognition

1. Choose **Project speech (auto)** or an individual source. Auto selects one audible source per interval, preferring voiceover, multicam reference audio, video audio, then ordinary audio. When several voices play at once, choose the intended source explicitly. Use **Play / Stop** to check a source in the list.
2. Select **Speech language** or **Auto**. For a single language, an explicit choice can help with noisy recordings.
3. **Whisper Base**, about 60 MB, is quicker. **Small**, about 190 MB, usually recognises better and needs more time and memory. **Download model and recognise** downloads it on the first run.
4. **Recognise speech** reads the audio and shows progress. **Cancel** stops recognition. The result is added as separate editable captions.
5. Repeating recognition for one source replaces its auto captions. Repeating auto recognition for a whole scope replaces auto captions in that scope. Editline asks before replacing manually corrected auto captions. Reusing the same language and model can reuse cached recognition. Changing either runs a new analysis.

Auto captions remember their source and can move with it. An edited caption moved outside its original file's span can regain its link when moved back into range.

<a id="composite"></a>
## Overlays, masks, and split screen

### Video overlay

Use **Video → Add overlay** to place a second file over the edit. Drag the layer and trim its edges on its lane. The edges can snap to video clip boundaries. **Edit overlay** opens its settings and **Delete overlay** asks for confirmation. Tap the speaker on the layer to toggle its sound.

| Setting | Effect |
|---|---|
| **Mask** | Move and pinch to position and size the visible region. Shapes include circle, oval, rectangle, rounded rectangle, diamond, horizontal, vertical, diagonal, heart, and star. Tap the oval icon again to turn it. |
| **Frame** | Move or zoom the picture inside the mask. **Crop** selects the source area. |
| **Edge softness**, **Opacity**, **Invert** | Soften the border, adjust layer visibility, or reveal the outside of the mask. |
| **Normal**, **Multiply**, **Screen**, **Overlay** | Use standard transparency, darken by multiplying, brighten, or mix for contrast. Screen works well for a beam of light on black. |
| **Entrance / Exit** | Independently choose **Cut** or **Fade**, with a duration for the fade. |
| **Overlay sound** | The speaker toggles sound. Adjust the selected overlay's level in **Sound**. |

### Split screen

**Video → Split screen** offers layouts with one to four zones. In multicam, choose **Split current shot** or **Split the whole multicam**.

| Zones | Layouts |
|---|---|
| 1 | **Full frame**. |
| 2 | Equal or wide-left columns, equal or tall-top rows, and two diagonal directions. |
| 3 | Three columns, three rows, one large left zone and two right, one large top zone and two below, and three diagonal bands. |
| 4 | 2 × 2 grid, one large left zone and three right, and a four-zone diagonal grid. |

1. Select **Zone 1**, **Zone 2**, and so on. **Choose video** selects a file or available group angle. Zone 1 starts with the original shot. **Restore shot** brings it back. **Remove** clears an extra zone.
2. **Zone boundaries** moves the dividers. **Frame** positions or zooms the image within the active zone. **Crop** selects its source region. Images are fitted to fill the zones.
3. Use the speaker and **Zone volume** to control zone audio. The reference audio has a separate control.
4. In **Entrance and exit**, **Project background** shows the project colour behind the opening zones. **Original shot** uses the existing shot under them.
5. **Cut** changes instantly; **Fade** animates opacity; **Moving edge** slides the boundaries from a full-screen first zone; **Panels in sequence** reveals each zone in turn; **Flip panels** opens or closes panels. **To next shot** uses footage before the next ordinary video's in-point and shortens to fit. It becomes a cut when there is no suitable source or spare footage.
6. **Save** applies the changes. The delete icon removes a group layout. **Use group layout** clears a local override. **Full frame** can override a group split on one shot.

<a id="multicam"></a>
## Multicam

A group contains synchronised camera footage and reference audio. It appears as a single block with shot thumbnails in the root timeline. Open its pencil to edit inside it. In the root, **Multicam** lists groups and **New group** creates another. Each group has its own name, members, and edit.

### Group setup and synchronisation

| Control | Action |
|---|---|
| **Group name** | Names the group in the project and group list. |
| **Search by name**, **Selected** | Find media and locate files already marked in the picker. |
| **Checkbox** | Selects or deselects a file. Tap its name or thumbnail to play or pause its preview. |
| **Angle 1, 2, …** | Assigns recordings to the same physical camera track. Multiple files from one camera can share a number. |
| **Cutaway** | Adds material that does not have to match the reference audio. It appears in the cutaway library. |
| **Reference sound**, **Play / Pause** | Choose and check a recording or a video's sound as the reference. |
| **Apply** | Saves the name and group membership. The dialog flags existing shots that may lose an angle. |
| **Synchronise** | Compares audio over the recordings and reports progress. Separate files from one camera can occupy different time ranges. |
| **Reset and synchronise** | Recalculates after confirmation and clears previous group editing or cutaway decisions covered by the reset. You can undo the operation from History. |

Tap **Check placement** to resolve an uncertain match. **Add sections** uses the proposed matched ranges; **Keep the full file** uses the best available offset; **Set angle start here** aligns the start to the cursor; **Use as cutaway** moves it to the cutaway library. **Not now** closes the decision. If drift is reported, check the beginning and the end. Hold and drag a waveform to align manually. Tap an angle to see and hear it. Tap the result lane or **Back to result** to return to the edit.

### Editing inside the group

| Control | Action |
|---|---|
| **Done** | Returns to the project. |
| **Crop / Edit layout** | Changes the current shot. A source-level crop also applies unless the shot has its own crop. |
| **Split** | Adds a cut at the playhead and keeps the existing angle on both sides. |
| **Angle** | Replaces the selected shot's camera over its bounds. Available choices cover the interval. |
| **Join** | Removes a boundary between continuous sections of the same source when cropping and layout are compatible. Choose **With previous shot** or **With next shot** if both qualify. |
| **Move cut** | Highlights the nearest eligible boundary for the chosen shot. **−1 / +1** move by one frame, and **To playhead** moves to the cursor if there is enough material. |
| **Cutaways** | Opens the library. Search, add, play, delete, or return a recording to synchronisation. |
| **Find shots** | Detects scene changes within longer cutaway material. Tap a suggested shot to see its first frame. |
| **Insert cutaway / Edit cutaway** | Places a chosen range at the playhead or adjusts the source in- and out-points. Zoom into the trim strip and check the active edge in the preview. |

Hold a timeline cutaway to move it. Its edges can snap to neighbouring boundaries. Removing every video from a group clears old cuts, layouts, and shot crops. The reference audio remains accessible.

<a id="montage"></a>
## Automatic montage

Open **Auto montage**, choose a scenario and dynamics, then **Build the montage → Build**. The panel shows information about the source material, duration, and unavailable angles. Editing a group rebuilds its automatic angle selection while keeping manual decisions. Running at the root rearranges ordinary clips around multicam groups. **Restore pre-montage clips** returns the root project to its original sequence.

| Scenario | What it favours |
|---|---|
| **Travel** | Relaxed changes of location and longer shots. |
| **Music video** | Beat, energy, and musical accents. |
| **Action** | Short runs of cuts in energetic passages. |
| **Vlog** | Longer sections so the action remains readable. |
| **Slideshow** | More time to look at photos and still shots. |
| **Timelapse** | More active editing with shorter shots. |
| **Custom** | Set **Shot length**, **By beat / By time**, and **More often / Less often** for angle changes. |

**Even** maintains a calm cadence; **Rhythmic** cuts more often using the grid; **Dynamic** speeds up around accents and leaves breathing room; **Mood** favours longer shots; **Shuffle** varies the pattern between runs. Without a beat grid, the editor can use even intervals.

### Angle roles and cutaways

Use **Auto montage → Camera roles** inside a group. Roles apply to all recordings assigned to the camera.

| Role | When it is used |
|---|---|
| **Auto** | A regular angle. The main one takes priority when available. |
| **Main** | Holds the shot while it has footage. Only one camera is designated main. |
| **Backup** | Fills holes when main and regular angles are unavailable. |
| **For accents** | Briefly turns to a synchronised angle at a drop for up to 2.5 seconds, within the available footage and montage interval. |

Choose **Any shot size**, **Wide**, **Medium**, or **Close-up** separately. Wide establishes space; medium shows a performer in context; close-up draws attention to a detail. Similar candidates are ranked by a visible change of size. Among accent cameras, a close-up takes priority. This build uses the size you assign, and has no automatic camera-shake or action-axis detection.

For **Cutaways**, choose **Accents**, **Fill gaps**, or **Manual only**. The first can add cutaways around suitable accents, the second uses them when synchronised footage is absent, and the third leaves placement to you.

<a id="export"></a>
## Project export

Tap the save icon. **Fast — as shot** copies compatible video data without re-encoding and uses keyframe starts. **Precise — re-encoded** uses exact edits and renders colour, crop, framing, still durations, text, backgrounds, and compositing. Multicam, the work range, photos, solid clips, overlays, layouts, or the Editline ending require precise output. In an otherwise fast-compatible project with source colour adjustments, Precise is suggested; Fast uses the original colour.

| Option | Action |
|---|---|
| **Work range only** | Exports between the In and Out marks, with the corresponding audio and text. |
| **With sound** | Includes the project sound mix. Fast video copying can still create a new audio mix. |
| **Include subtitles** | Toggles captions independently of titles. |
| **Save / Stop** | Starts or cancels export. Connect the camera if required source files are unavailable. |

**Export complete** includes a preview. **Share** opens Android sharing, **Open in another app** sends the result to a player, and **Done** closes it. Exports are saved to the phone gallery in **DCIM/Camera**, with the project name and export date and time. The project itself remains editable.

<a id="camera"></a>
## Connecting and shooting with the camera

### Connection and shooting controls

- **Find camera** starts first-time setup. Select the matching camera name if more than one is present. **Retry** tries again and **To files** opens the library when setup completes. Later, **Connect** can wake the remembered camera.
- **Connect with live view / Connect over Wi-Fi** enables live view and card access. Bluetooth alone is enough for some recording controls, including **Wake up and start recording**. The Android app icon's **Start recording** shortcut can start the remembered camera over Bluetooth.
- In the **Camera** tab, live view is above the settings and the modes and shutter are below. Rotate the phone sideways for full-screen live view. Streaming may lock the camera's own menu.
- The **shutter** captures a photo or starts/stops a video. **Pause** pauses recording. When supported, some settings such as exposure, white balance, or field of view can change while paused.
- **Mark** adds a flag, **Photo while recording** takes a still without stopping video, and **×2** toggles available zoom. In TimeShift, **Auto / Normal** changes the speed while recording.
- **Save battery** switches camera Wi-Fi and live view off until recording ends. Bluetooth still provides the timer and Stop. If notifications are allowed, you can also stop recording from the phone's notification with its screen off.
- The indicators show estimated remaining time or photo count, card space, and camera/Pod battery levels. **⋮ → Camera** shows connection, model, firmware, serial number, card state, and connection controls. **Disconnect** ends the connection manually.
- When idle, the app may disconnect after roughly three minutes in the background or five minutes on screen. Recording, downloading, exporting, and active camera playback keep the connection. When recording in the background, the live stream may pause to save power.

### Camera modes

| Mode | Use |
|---|---|
| **Video**, **PureVideo** | Ordinary recording or low-light recording. |
| **Slow motion**, **TimeShift**, **Timelapse** | High-frame-rate capture for slow motion, accelerated footage while moving, or interval capture over a process. |
| **Loop** | Repeated recording with a limited retained window. |
| **FreeFrame** | Allows later reframing. The preview shows 16:9 and 9:16 guides. |
| **Toddler Titan** | A first-person shooting mode on the camera. |
| **Photo**, **Burst**, **Interval**, **Starlapse** | Single photo, series of photos, repeated interval captures, or star trails. |

### Shooting settings

Available values depend on the model, firmware, shooting mode, and current settings. The camera supplies its compatible values. A grey value may need to be set on the camera itself.

| Group | Control | Effect |
|---|---|---|
| Frame | **Aspect ratio**, **Resolution**, **Frames per second** | Set the shape, pixel dimensions, and frame rate. Photo resolution is shown in megapixels. |
| Frame | **Field of view** | Changes how much is visible and how it is projected: ultra-wide, dewarp, linear, and horizon options where available. |
| Frame | **Format** | Selects the capture format. **PureShot + RAW** adds the RAW file to the processed photo. |
| Frame | **Interval**, **Burst**, **Burst cache** | Set time between frames, number of frames in a burst, and whether burst buffering is used. |
| Frame | **Duration**, **Output** | Set the duration limit or the result type in Starlapse. |
| Frame | **Timer**, **Live photo** | Delay the shutter or capture motion with a photo. |
| Stabilization | **FlowState**, **Horizon lock**, **Anti-blur** | Change stabilization strength, horizon correction, and available blur reduction. |
| Colour | **Filter**, **HDR**, **LOG** | Apply a shooting look, select high dynamic range, or use a log profile for grading. |
| Colour | **Sharpness**, **Brighten**, **Smooth** | Adjust in-camera sharpening and portrait processing. |
| Exposure | **Mode**, **ISO** | Choose automatic or manual exposure. ISO sets sensor sensitivity or an automatic ceiling. |
| Exposure | **Shutter**, **EV** | Set exposure time per frame and bias automatic exposure. |
| Exposure | **White balance**, **Metering** | Set neutral colour and the area used for exposure, such as the frame or a face. |

**FlowState** offers Off, Low, Standard, or High where permitted. **Horizon 45° / Horizon 360°** specify the rotation range in which the horizontal view is maintained. Filters include Standard, Vivid, Vintage film, Contrast film, Film, Night film, Glow, Selfie, Frosted CCD, Amber CCD, and Blue CCD. They affect camera capture; the file's Colour editor applies a later grade.

**Auto ≤ …** caps automatic ISO and a number fixes it. A shutter value such as 1/100 is a fraction of a second. White balance may be automatic or specified in kelvin. Matrix metering considers the full frame and Face gives priority to the face. Burst shows a frame count over a number of seconds. **No limit** leaves recording to end manually or according to camera conditions. Starlapse output can be video, star trails video, or a star trails photo.

For other cameras use **⋮ → Another camera (alpha)**. Choose a series, join its Wi-Fi manually, then use **Find camera**, **Refresh the list**, or **Download**. **Select all** selects the displayed files and **Send the camera profile** prepares compatibility information. Full shooting controls in this guide are for the GO Ultra.

<a id="settings"></a>
## App settings

| Control | Action |
|---|---|
| **⋮ → Settings → Connect GO Ultra** | Starts the camera setup wizard from editor mode. |
| **Theme** | **As on the phone**, **Light**, or **Dark**. |
| **Language** | Sets interface language. The UI supports Russian, English, French, Italian, Spanish, German, Portuguese, Turkish, Simplified Chinese, and Japanese. Some newer strings may appear in English. Help is available in English and Russian. |
| **Colour correction in project preview** | Toggles source grading in the project preview. Precise export still uses the source settings. |
| **Startup sound** | Controls the app's start-up sound. |
| **Preview cache** | Sets the lightweight copy limit: 512 MB, 1, 2, 4, or 8 GB. **Clear the preview cache** frees space for cached copies and temporary segments. They may be recreated. Projects and originals are stored separately. |
| **Speech recognition cache** | Shows saved results and downloaded models separately. **Clear the recognition cache** removes cached recognition results, keeping the models and captions already added to projects. |
| **About** | Shows version, build number, type, and build time. |
| **Help** | Opens this guide offline. Use the language link to switch between English and Russian. |
| **Check for updates** | Looks for a release immediately. Automatic checks run at launch and then once an hour while the app is open. **Later** snoozes the reminder for that version for a day. **Skip this version** hides the offer for that release. |
| **Set up the camera again** | Restarts the connection wizard. |
| **Send log** | Prepares the app log for Android sharing. |
| **Diagnostics / Settings self-test** | Debug build tools for checking connection and settings. The self-test requires a connected camera. |

<a id="workflows"></a>
## Workflows

### Quickly shoot and save a highlight

Connect GO Ultra and choose a shooting mode. Press **Mark** at key moments. Open the saved file, review **Highlights only**, adjust the pieces, then choose **Save → Marked pieces only**. Choose **As shot** for a fast copy, or use a re-encoded export for colour or precise edits.

### A multi-camera concert

1. Import footage and the sound desk recording, or choose one camera's sound as the reference.
2. Create a group and assign one number per physical camera. Synchronise.
3. Check the first and last moments and review uncertain matches. Use unrelated material as cutaways.
4. In **Camera roles**, try angle 1 as **Main, Wide**, angle 2 as **Backup, Medium**, and angle 3 as **For accents, Close-up**. Build a montage, then refine shots with **Split** and **Angle**.
5. Check lip-sync and cuts. For a song excerpt, mark **In** and **Out** and use Precise export.

### A vertical vlog without a camera

Add clips and photos. Choose **9:16** and set Fit or Fill in project settings. Adjust framing on individual clips. Record a voiceover with the project sound turned down, and recognise the voiceover for captions. Raise captions if a platform's interface would cover them. Add a title and export.

### Music, travel, or sports highlights

Arrange your music and use short same-row overlaps for crossfades. Put ambience or speech on another row. Check **Tempo** and the metronome, then mark the main accent in **Drops**. Try **Music video**, **Travel**, or **Action**. Create a variant to compare a different montage.

### Interview or tutorial

Place speech prominently and keep the music low on a separate row. Choose the specific microphone track for captions. Review spelling and names. Use **Nameplate** for speakers and **Chapter** for topics. Use the work range to export an excerpt.

### Two pictures at once

Use **Split screen** to compare recordings. Set a source for each zone and adjust the divider. For a light beam or fog layer, use an overlay, **Screen** blend mode, a soft mask edge, and low opacity. Turn off overlay sound and preview its entrance and exit on a loop.

<a id="faq"></a>
## Frequently asked questions

**Can I work without a camera or internet?** Yes. Local media, projects, editing, export, and the bundled guide are available offline. Internet is needed for updates and initial Whisper model downloads.

**The camera is connected. Why are there no files or live view?** Check **⋮ → Camera**. Bluetooth supports recording controls. Wi-Fi is needed for the card and live view. Review system prompts, Wi-Fi, and VPN routing. During Save battery, camera Wi-Fi returns after the recording ends.

**Why does export ask for the camera when a thumbnail is visible?** The thumbnail can still be cached. Reconnect or download the original. If the file was removed, restore a copy and check that Editline can still read it.

**Why are Angle or Join disabled?** Replacing a shot requires a synchronised angle covering its entire span. Joining needs a continuous stretch from one source with compatible framing and layout at the edit. Two different files from the same camera can still be separate shots.

**Why is Fast unavailable?** Work range, multicam, text, project format changes, custom background, crop, and split layouts need frame processing. An otherwise compatible project can use Fast with source colour, even when grades are stored on its files.

**Why did my cropped shot look softer?** The visible source region may have fewer pixels than the output. Reduce the zoom or the output resolution, or use footage filmed at a larger resolution.

**Can I export titles without subtitles?** Yes. Turn off **Include subtitles** in the precise export dialog. Titles are handled separately.

**How can I review one section repeatedly?** Mark **In** and **Out**, then use **Loop** or **Play from start**. To save that section alone, select **Work range only**.

**What if the metronome is on the wrong beat or drifts?** Find a place with a clear pulse and check BPM. Set **Downbeat here**, or **Tempo change here** when the tempo changes. For steady music, use **Make tempo constant** and check beats near the end again.

**Why did a drop not cause a flash?** Drop markers guide the montage. They can influence cuts, cutaways, and accent cameras. Add your visual effect at that position manually.

**Why are some words missing?** Check the source, language, and speech level against the music. Try Small or a single source. To force a fresh run with the same model and language, clear the recognition cache.

**How do I remove a clip without losing the source?** Use **Remove track** or the clip's × in the project. **Remove from app list** forgets a library link. **Delete from camera** removes the card original after confirmation.

**How does a variant differ from an exported copy?** A variant is an editable version inside the project. An export is a new media file for playback or sharing.

**What can I do if multicam playback stutters?** Let the lighter preview copies finish. Try downloading unavailable originals or turn off colour in the project preview. These steps do not change precise export settings.

**Why did To next shot use a cut?** It needs source footage before the in-point of the next ordinary video. Try the transition with an incoming clip whose start has been trimmed.

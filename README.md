# ComfyChair (modded fork)

Forked from [legal-hkr/comfychair](https://github.com/legal-hkr/comfychair), now up to date with v0.10.1. All credit for the app goes to the original author. The changes are made directly in the source code; the changelog below lists them.

**My personal spin on ComfyChair: QoL tweaks and new features built around how I actually use it. The real credit goes to its developer. This app is a godsend.**

### Which APK to install
Releases are on the [Releases page](https://github.com/Sarcoma1942/ComfyChair/releases). Each one has a single APK, **ComfyChair-mod-N-normal.apk** (app id sh.hnet.comfychair.mod), and the app updates itself from it.

Earlier builds, up to 370, also came with "enhanced" APKs under Prime Video's and Netflix's app ids. Those are no longer made and don't get updates: back up in Settings > Backup and Restore, install the normal APK and restore there.

## Changelog

### Sarcoma1942 builds (Releases: build-N)
- **Build 388:** **Watching videos, with your own buttons, and notes that say what people really do.** In **Library > Watch a video**:
  - **Buttons, like the ones for pictures.** Tick what you want under **What to write about**: People, Clothes, Movement, Hands, Face, Camera or Background. Each one is looked at by itself and gets its own card, or one for each person.
  - **Make your own** with **New button**: say what to look for in your own words, and **Make my wording clear** tidies them up. You choose how much it writes, Close-up included, and what kind of card it makes. Hold a button to change it. The ones you'd already made are still there.
  - **The whole clip** writes down everything, as before. It's now asked in two parts: first who is there and what they do, then the place, camera, light, style and sound. Your PC follows the hands, heads and eyes moment by moment before it writes, so there's less "a person does something".
  - **Add to notes you already have:** tick just a button on a watched video and tap **Look for these and add them**.
  - It takes a bit longer, as each thing is a question of its own.
- **Build 385:** **A rest before big MiniMax clips**, so making several in a row is easier on your PC.
  - Your graphics card gets **10 seconds** off before every full size MiniMax clip, wherever it's from: the MiniMax page, Create, films, stories and adventures. ComfyUI takes the break itself, so it also works for a long queue with the phone asleep.
  - Tiny previews, pictures and SDXL go straight on.
  - Change it or turn it off in **Settings > Generation > Rest before big clips** (5 to 60 seconds). It's part of Backup & Restore.
  - It needs the **KJNodes** node pack in ComfyUI (Impact Pack works too). If none is there, the app says so.
- **Build 380:** **More angles, time left, sound, and takes that stack.**
  - **15 new angles on Previews > MiniMax**, which makes 25 to choose from, up to 10 in a set: waist up, face only, feet, over the shoulder, other side, back corner, drone, on the ground, hip height, tilted, peeking through, through their eyes, reflection, fisheye and long lens. They're sorted into Near and far, Around them, High and low, and Something different.
  - **Time left:** while a set is made you see how much is done in %, about how many minutes are left and when it's ready. The first set takes a moment before it can tell, as the app learns how fast your PC is. If something else is ahead of it, it says it's waiting its turn.
  - **Another take** goes below the ones you have, all on one page. Each take ends with its own **Watch the clip**, a heart that keeps all its pictures, and a bin. You can ask for more takes while one is still being made.
  - **Sound in the clip:** a switch for when you want to keep the clip as well.
  - **Details is now Hands.** Asking for hands and clothes gave everyone gloves.
- **After build 370:** releases only have the **normal** APK. The Prime Video id and Netflix id ones are no longer made.
- **Build 370:** **New person** in the Library is now at the right of the People heading, like New outfit and New card on the other shelves.
- **Build 367:** **Many angles of one scene, from a single MiniMax clip.**
  - **Previews has a third page, MiniMax, next to Pictures.** Type an idea or use your cards, choose the angles, and MiniMax films your scene as one short clip that cuts from angle to angle. As it's all one clip, the people and the place stay the same.
  - The app finds the sharpest moment of each angle and saves it as a picture in full quality. Tap one to see it big, sharpen it, edit it or animate it.
  - Choose 4, 6, 8 or 10 angles, or pick your own: wide, close-up, from the side, from below, from behind, from above, front corner, far away, straight down and details. You also choose how long the clip stays at each.
  - **Another take** films the same scene again with a new seed, and **Watch the clip** plays the clip itself.
  - The pictures stay out of the Gallery until you hold one or tap **Keep all**.
  - If MiniMax skips an angle, the app says how many it found. Longer at each angle usually helps.
  - The sets are part of Backup & Restore.
- **Build 364:** **Tags on LoRAs, and the Library's LoRAs in colour.**
  - **Tags:** hold or tap a LoRA and give it tags, with commas between them. When a prompt has one of those words, the app offers that LoRA just above it: **Add neon night**, "dances" is in your prompt. Tap to add it, or × to leave it out. It never adds one by itself, and only offers LoRAs made for the model you're using.
  - It works wherever you write a prompt: the board on Create and the Storyboard, Previews, the Test tab, Picture, Edit and Others, stories and adventures. Older video workflows with separate LoRA lists for high and low noise are left out.
  - **Library:** every LoRA is there straight away, as coloured bubbles split up by model (MiniMax H3, SDXL, Pony, Wan and so on). One in the wrong place moves when you change what it's made for.
  - Tap a bubble there to add tags. Tags you've used on other LoRAs are listed, so you can put them on with a tap.
  - Find a LoRA by its name, note or tag.
  - Tags are in Backup and Restore.
- **Build 363:** **A prompt helper and a word counter, for Test and Previews.** Type a rough idea, tap **Write it for SDXL** or **Write it for MiniMax H3**, and the Qwen on your PC writes it out the way that model likes it.
  - **Pictures** (Previews > Pictures, and a new picture test): short phrases with the important things first, and a negative prompt to go with them. It goes by the model you've chosen. The little arrow beside the button changes that to Pony, Illustrious, or Flux, Qwen and others.
  - **Clips** (Previews and Test): **New** now has **My cards | An idea**. An idea is written out as a whole scene, with what happens step by step, camera, light and sound. The people on Create can be in it. You can also skip the button: an idea you leave rough is written out by itself when the clips are made.
  - **Back to my words** brings your own words back, **Write it again** has another go at them.
  - **The word counter** is under every prompt, and says when it's a good length for the model or too long for it.
  - The picture test has its negative prompt right there too, and it says so when CFG 1 makes that do nothing.
- **Build 349:** **Test several LoRAs, each at several strengths.** On the Test tab, for clips and pictures, **Different LoRAs** has a new switch: **Each at several strengths**. Every LoRA you pick is made at each strength you tick, all with the same seed, with one without any for comparison.
  - It says how many that makes before you start.
  - They're shown LoRA by LoRA, with the strength on each one. The name and strength are under the picture when you open it.
  - The switch and the strengths you ticked are remembered. With it off, each LoRA runs at the strength you last used for it, as before.
- **Build 346:** **Always-on LoRAs and all the options, right in the picture test.** New test on Test > Pictures has two new parts.
  - **Always on** shows the LoRAs that are in every picture of the test, such as a 4-step one. Add one with **Always add a LoRA**, tap it to change how strong it is, or take it off with the ×. They stay on for your other pictures too.
  - **Options** shows the sampler, scheduler and CFG, and opens all the settings. The scheduler is under **Sampling**.
- **Build 342:** **Test LoRAs on pictures too, and pick them from your own folders.** The Test tab has **Clips | Pictures**. Pictures makes the same picture side by side with different LoRAs, or with one at several strengths, always with one without, all with the same seed.
  - The LoRAs already on for your pictures, such as one that makes SDXL quick, stay on in every picture of the test, and it says so. Prompt, workflow and size are those of the picture screens, and the prompt can be changed right there.
  - Tap a picture and swipe through them, with the LoRA and its strength written underneath. Hold one to use that LoRA at that strength for your pictures, or to keep the picture in the Gallery. The others stay out of it.
  - **Choose LoRAs** opens like a file picker, for clips and pictures: go through the folders on your PC, tick some, a whole folder or **Select all**, then OK or Cancel. It opens where you last picked from.
  - The words a LoRA listens for now go into the prompt of pictures too, on the wall and in Create, not only of clips.
- **Build 340:** **Adventures: read and change a page before it's filmed.** Every page now stops once it's written, so you can read it and change whatever you like. Nothing is filmed until you tap **Film this page**. If you'd rather have pages filmed straight away, switch off **Let me read every page before it's filmed** in the adventure's menu.
  - **Have a part rewritten:** tap one or more sentences, say what should change, like "make this more scary", and only those are written again. **Undo** brings the old words back.
  - What you type under **Something else…** is shown above the page it led to, and **Change my idea** has the page written from another one.
  - You say whether the story ends with a page or goes on. If you change the words, new choices are thought of to fit them.
  - Going back to an earlier page no longer hides the pages after it.
- **Build 338:** **Small pictures first on the wall, made in full when you tap one.** As with the tiny clips, the wall now fills with small, quick pictures. Tap one and it opens straight away, and your PC makes it in full while you look at it.
  - The full one is made from the small one: enlarged, then partly redrawn at your own size. So it stays close to what you tapped, with the detail drawn anew.
  - Swiping to another in the viewer and staying on it makes that one in full too. Holding one on the wall makes it in full and keeps it in the Gallery.
  - Under the three dots: **Small first**, **Tiny first** (quicker still, but faces and bodies go wrong more often) or **In full straight away**, as before.
  - A workflow this can't be done with has its pictures made in full, as before.
  - Fixed: pictures that were being made as the app closed could go missing from the wall, and leave it paused.
- **Build 331:** **The prompt stays under the wall of pictures.** Change it a little or completely, tap the arrow, and the wall goes on with the new one. Each prompt is written out between two lines above its own pictures, so you can see where one ends and the next begins.
  - What was still waiting for the old prompt is dropped, so the new one starts straight away.
  - Going back to an earlier prompt: the pen beside it on the wall puts it in the bar again. A tap on a long prompt shows all of it.
  - **The negative prompt has its own line** under the prompt, on the wall and in **Create > Others**. It's only there for workflows that have one.
  - A new wall, the other walls and Delete are under the three dots. Pause and how many across are beside Clips and Pictures.
  - The wall stays where you left it, and opens at your last prompt.
- **Build 329:** **No more empty line above the tabs.** The queue and the settings are now at the end of the tabs, and stay put when you push the tabs along. The row above the tabs is only there when a page has buttons of its own for it, such as New, Across and Delete on a wall of pictures, so the page gets that room the rest of the time. The queue's button shows how many jobs are waiting or running.
- **Build 326:** **A Test tab.** See side by side what a LoRA does, in tiny clips of your cards on Create, all with the same seed. Tap **New test** and pick one of two:
  - **Different LoRAs:** one clip without any and one with each you tick. This was under Previews before; the comparisons you made there have moved here.
  - **One, by strength:** one clip without it and one at each strength, 0.40 to 1.20 to start with, so you can spot the best one.
  - Hold a clip and tap **Use it at 0.60 on Create** (or whichever it is) to put that LoRA on your board at that strength. Tap a clip to have it made in full.
  - Your tests stay there, each by the name of its LoRA. They're in the backup.
  - The main tabs can be pushed along when they don't all fit, at the bottom or along the top.
  - The button that starts previews stays in sight, however long the page over it is.
- **Build 317:** **LoRAs on the board.** Create has a new **LoRA** row, and a **LoRA** tab beside the others under it. Drag a LoRA up, or tap it, and what you make next has it. Tap it on the board to change its strength. Drag it to the bin, or tap its ×, to take it off. Up to five at a time.
  - **Notes on every LoRA.** Hold one in the tray, or tap it on the board, and write down what it really does. The note shows on the LoRA itself, and you can search by it. (Notes were there since build 57, but only deep in Options. The ones you wrote are still there.)
  - **Words it listens for.** If a LoRA needs a trigger word, type it once and it goes into the prompt by itself whenever that LoRA is used.
  - **Compare LoRAs with Tiny previews.** In **Previews**, tick the ones you want to try. You get one tiny clip without them and one with each, all with the same seed and with their names on, so what differs is the LoRA.
  - **Films, stories and adventures too.** Each scene can have its own. Change a scene's LoRAs and the app asks if you want them in the whole film. A story has them beside its time and place, and an adventure when you begin one.
  - **The picture wall** has a LoRA button next to **Fill the wall**.
  - **Only those that fit are offered.** H3 LoRAs do nothing for SDXL and the other way round, so the app goes by the file's name and what's written in the file. Where it can't tell, the LoRA is shown everywhere until you say what it's for. **All** always shows every one.
  - A LoRA your PC no longer has is crossed out and left out, instead of the whole clip failing. LoRAs set in H3's Options still count, and are shown on the board.
  - **Library** has a LoRA shelf at the end, for reading and writing notes. It's all in the backup.
- **Build 314:** **Walls of pictures.** The **Previews** tab now has **Clips** and **Pictures**. Under Pictures, describe something, choose your image workflow (SDXL, say) and tap **Fill the wall**. The page fills with takes on it, each made in full at your own size, and more are made as you scroll.
  - Tap a picture to see it large, and swipe to the next. Everything you can do with a picture is there too: upscale, edit, animate and the rest.
  - **Hold a picture to keep it in the Gallery.** The others stay on the wall only, so the Gallery doesn't fill up with them. Their files are in `comfychair_wall` in your PC's output folder, and the app never deletes those.
  - It uses the same prompt, workflow, size and LoRAs as **Create > Others**. **New** begins another wall and keeps the old one.
  - Only four pictures are queued at a time, and none while you're not looking at the wall. **Pause** stops it.
  - The walls are in the backup.
- **Build 311:** **What you delete from the Gallery stays deleted.** A picture or clip the app had made could turn up again after the next refresh, because its file is still in your PC's output folder. As before, deleting only takes it out of the app: the file itself stays on the PC.
  - **Turn into cards** now takes you straight to the clip in **Library > Watch a video**, ready to be watched and turned into cards.
- **Build 306:** **The whole app has been laid out again**, with a new look. Everything it could do is still there, and the buttons now say what they do.
  - **The tabs are at the bottom, by your thumb:** Create, Previews, Films, Gallery and Library. The row above them has the parts of the tab you're in, or the page's own buttons, with the queue and the settings always at its end. If you'd rather have them at the top, there's a switch in **Settings > Look**.
  - **Create** has Video, Picture, Edit and Others. Others is where the older image and video screens are. **Fill it in**, **Surprise me** and **Previews** are always in the same place under the board, and Undo, Clear, Saved and Options have their names on them.
  - **Films is a page of its own.** Begin a story, a storyboard, an adventure or tonight's films from there, carry on with a story, and watch the films you've made. Story and Storyboard are next to it. It was behind a button in the Gallery.
  - **One menu for everything you can do with a picture or a video.** Open it and Save, Upscale, Edit, To film or Animate, and More are along the bottom. **More**, or a long hold, has the rest in groups: take it further, keep it or share it, and about it. Your newest result on Create has the same menu under **What next?**
  - **Animate** on a picture now uses H3, starting exactly from that picture. The older Image to Video is still in the menu, under **With the other models**.
  - **Library** has your cards and **Watch a video** side by side.
  - **New colours and lettering**, light or dark along with your phone. **Settings > Look** lets you choose one of them, or go back to your wallpaper's colours. The backup has these too.
- **Build 304:** **Tiny previews have their own tab.** **Previews** is at the top, right beside Create. All your previews are there, and **New** makes more from the cards you have on Create, so you no longer have to look for the button there (it's still there too). The number on the tab counts the previews and full clips on their way.
  - **They're smaller too.** Your PC now makes them at half the size it did, and there's an even smaller **Smallest** in the settings, a quarter of what it was. That's quicker, but faces far away get rougher. If a full clip comes out soft, choose **More detail** or a larger size. Previews are shown three across instead of two, and you can choose two, three or four.
- **Build 295:** **Surprise me: the people you tick do things together.** Tick two or three people and they're all in each mix, sharing the action, instead of taking turns alone. A hug is one hug between them, so H3 has no reason to make up somebody to be hugged.
  - It works for your own cards too: hugs, kisses, slow dances, holding hands and anything done to "someone" name both people, on Create as well.
  - **How many of them in each** still lets you choose fewer. A hug always gets two, even when you choose one.
  - With only one person ticked, actions that take two are left out, and the sheet tells you which.
  - When one does something to the other, such as a pat on the back, you get a mix each way round.
- **Build 289:** **Smooth every new clip.** One switch, and every video is made with twice the frames, so you needn't do it by hand afterwards. It's in **Settings > Generation**, and under **Upscale / smooth** on any video. It's off until you turn it on.
  - It counts for single clips and for those in films, stories and adventures, and for the whole clip you get from a tiny preview. Scenes still carry on from the clip as H3 made it.
  - It doubles the frame rate the clip would have had: 24 becomes 48, and 48 becomes 96. If that's more than you need, set **Frame rate** to 24 in H3's options.
  - It's done by your PC as part of making the clip, with the same model as **Smooth motion**. The backup has it too.
- **Build 288:** **Tiny previews: pick a clip before your PC makes it in full.** With your cards on Create, tap **Tiny previews** and your PC makes several small, quick takes of them. They play in a page you scroll through, and more are made when you reach the end. Tap one you like and only that one is made in full, at your own size and frame rate, with the upscaling you've set. It goes to the front of the queue; the ring shows how far it is, and another tap plays it.
  - The full clip is made out of the preview itself, not from its seed: the same seed at another size gives another clip. People, movement, camera and timing should stay as they were and the sound is the same, while small details are drawn anew. **Preview settings** has how close it stays, how small previews are and how many come at a time.
  - Hold a preview to hear it, make more like it, stop its full clip or delete it. **Surprise me** can make tiny previews of its mixes too; once there are cards on the board, its button is just the dice.
  - Full clips are made quicker with the 3D file of [Minimax_h3_latent_Upscaler](https://huggingface.co/LBH-123-AI/Minimax_h3_latent_Upscaler) in `ComfyUI/models/latent_upscale_models` (ComfyUI 0.44 or newer). Without it they're made a slower way.
  - Previews stay out of the Gallery and full clips go in it. The previews are in the backup too.
- **Build 287:** **Say it your own way under Make cards from a picture.** In the Library, make a **New button**, or hold one to change it. Type what it should look for however it comes out, then tap **Make my wording clear**. Qwen works out what you mean and turns it into a clear request: "there shoos n that" becomes the style, colour, material and laces of their shoes. If the button has no name yet, it gets one. Change the new words as you like, have them written again, or go **Back to my words**.
- **Build 285:** **Info lists the steps, scheduler and size for H3 clips too.** With the size the clip was made at, you also see the file's own size when it was upscaled.
- **Build 278:** **Clothing has its own tab and colour.** Clothes and hair are no longer mixed in with the people under Who. They have a magenta **Clothing** tab, and a row of their own on the board, so you can see at a glance who's there and what they have on. Drop clothes on a face as before, and the card shows who's wearing them. It's the same in the Library, Watch, Surprise me and the Gallery's **Find by cards**. Your cards are all still there; they've just moved.
- **Build 275:** **Choose your own adventure films.** On the Story tab, tap **Choose your own adventure**, or **New adventure** in the menu with your stories. Say what it's about in a line, tap your hero and anyone else from your library, and pick how long it should be. The first page is written and filmed, stops where something has to be decided, and shows two or three choices over its last picture. The next page is made from what you pick.
  - Not every choice is a good one. Some cost you, and one can end the story badly. You can always go back and choose again, and pages you've already seen play at once.
  - **Something else…** lets you type your own move.
  - When it's over, **Make it one film** joins the way you took. It's listed under **Films** in the Gallery too. Adventures are in the backup.
- **Build 272:** **The Info button shows the whole prompt.** It used to stop after five lines. The model, seed and the other settings now come first, and the prompt follows underneath in full, over the whole width. **File info** works for videos again too; it could say "Couldn't read this file".
- **Build 266:** **Sharpen has learned real faces, and there's a lot more to play with.** The small AI network was made for cartoons. It has now been taught on 2,800 real photos, mostly of people, so eyes, hair and skin come out clearly crisper. The new button next to **Sharpen** opens all of its controls:
  - **Clean up** smooths blocky and noisy patches as it sharpens, so higher amounts look less gritty.
  - **Colour pop** gives richer colour and contrast, and goes easy on skin. **Film grain** adds a light sprinkle that hides the plastic look. Each has its own plus and minus.
  - **Save sharpened copy** makes a copy of the clip that looks the same everywhere, up to twice as large, and puts it in your phone's gallery. The button next to it shares it. The clip itself isn't changed.
  - The line of **Side by side** can be dragged across the picture.
  - It says how long your phone takes for each picture. If that's too long to play smoothly, it goes over to a lighter network by itself.
  - Everything is remembered, is in the backup, and is in **Settings > Generation** too.
- **Build 256:** **Tonight's films: line up several stories and wake up to finished films.** On a story's scenes, tap **Make it tonight**, add other stories, put them in order and pick a time. At that time the phone wakes up by itself, sends everything to your PC and goes back to sleep. Now and then it looks in to fetch the clips and has anything that went wrong made once more. At the end it joins the films and leaves a quiet notification.
  - Leave your PC on and the phone on Wi-Fi. If the app offers **Let it run at night**, tap it, so the phone doesn't put it to sleep before the start.
  - The menu with your stories has **Tonight's films** too. It shows how far each film is, and you can stop them all there.
- **Build 250:** **Choose how strong Sharpen is, from +1 to +10.** There's a plus and minus next to **Sharpen** in the full screen player, so you can see each step as you tap, and the same in **Settings > Generation**. +1 is what it did before. Sharpen is now on by default, at +3, and the app remembers the amount you pick. It's in the backup too.
- **Build 246:** **Sharper videos while they play.** The full screen player has a **Sharpen** button. Your phone's own graphics chip then doubles each picture with a small AI network and sharpens it as the clip plays, so there's nothing to wait for and your PC does nothing.
  - **Side by side** shows the left half as it was and the right half sharper, playing or paused, so you can see what it does.
  - It stays on until you turn it off. It makes what's in the picture crisper; it doesn't invent new detail the way Upscale on the PC does. Videos larger than about 1080p are only sharpened. The saved file isn't changed.
- **Build 242:** **Short actions are written out in full before they're filmed.** H3's guide asks for 350 to 500 words and a few cards come to about 20. Now Qwen first writes each scene out: hands, fingers, face, what is held and how, how clothes come undone, in the time the clip has. All scenes of a film or story are written first and only then filmed, so the two models don't take turns. A scene made again isn't written again unless it has changed. The eye button shows the full text, and there you can edit it, have it written again or switch this off ("Write scenes out in full first"). Prompts you write yourself, Edit and Still are left alone. If the server has no model for it, your cards are used as they are. You can put the phone away while it writes, but don't swipe the app closed until that's done.
- **Build 240:** **Scenes of a story no longer keep showing the same thing.** When a story is laid out, each scene is told what comes after it, so it's less likely to run ahead. A scene that still shows what another one did is rewritten by Qwen by itself. If one is left, it says "Shows the same as scene 3" with a **Rewrite** button.
  - **Rewrite this scene** is in every scene's menu. Say what should happen in it, or leave it empty and Qwen thinks of something the other scenes don't have. The rest of the story stays as it is, and **Undo the rewrite** brings the old one back.
  - **The Film check waits for the whole film.** All the clips are made first, and then Qwen watches them, so your PC no longer goes back and forth between the two each time the story changes place.
- **Build 231:** **Plus and minus for the film's length work for short stories too.** A short story could only be 30 seconds long, so both buttons were off. Any story can now be told in anything from one clip to at least 2 minutes. Below a minute the buttons go up and down by one clip, and the app says so when there isn't much in the story for the length you pick.
- **Build 229:** **See how far your film is and when it's ready.** The clip being made shows a ring with the percentage done, clips waiting for their turn show a clock, and under the film it says about how long is left and what time it will be ready. The first film is needed to learn how fast your PC is; after that the time is there sooner. The same goes for storyboards.
  - A film being made no longer shows up in the queue as another client's nameless "Job". It's listed among your own jobs by its name, with how far it is. What Qwen is writing or watching for you is named too.
- **Build 224:** **Films made from your stories are listed under Films in the Gallery.** Open **Films** and they come first, under "From your stories". Tap a finished one to watch it, or an unfinished one to go on with it; the pencil opens the story. When a story is laid out, things people do no longer end up as things they say, and words no longer end up among what they do.
- **Build 222:** **People act instead of reading their actions out.** H3 tends to fill a clip with a voice when nothing says otherwise, and could speak the prompt itself. It's now told that people move silently, or are silent until their first line, and gets real sounds to make when you add none. Prompts typed without sections are laid out for H3 too.
- **Build 219:** **Clear the board in one tap, and time periods that last.** A red **Clear** button above the cards takes everything off the board. Undo brings the cards back, and it asks first when pictures, clips, sounds or your own words would go too. A time period now also changes the place, so a "modern living room" becomes one of that time, and it's said again with the clothes and the action, so the clip shouldn't jump back to today halfway.
- **Build 217:** **Change the story now really changes it.** Qwen mostly copied the old story out again. Now you pick what the change is about, the **beginning, one part, the ending or all of it** (it guesses from your words), and Qwen writes that afresh and leaves the rest alone. The app shows you **What changed**: the old words crossed out, with the new ones under them.
  - Story: when two people did something one after another, the second one's action could be given to the first. Everybody gets their own again. Lay out the scenes again to have it put right in a story you've made already.
- **Build 208:** **Turn a SillyTavern roleplay into a film.** Tap **From SillyTavern** on the Story tab and pick a chat, group chats too.
  - Pick from which message to which, and what you're called in the film. The chat is told as a story, with everybody by name, and is ready to cast.
  - Thinking, asides in ((brackets)), code and pictures are left out. Nothing in SillyTavern is changed.
  - It looks for SillyTavern on the same PC as ComfyUI, on port 8000. You can type another address, and sign in if yours has a password.
  - Write me a story now writes in the language of your idea.
- **Build 206:** **A narrator for your films.** In **Finishing touches**, a voice reads the parts of the story that nobody says out loud, over the scenes:
  - It uses the voices of Voice Bridge, the acted ones too. Put in the same address as in Tavern Phone once, then choose a voice and hear it.
  - **Write it for me** has the text model write a line for every scene, in the story's own words where they fit and no longer than there's time for. Scenes full of talk stay without.
  - Every line can be changed, emptied or heard on its own, and you can write them all yourself.
  - The clips and the music go quieter while the narrator talks.
- **Build 202:** **Film check.** Qwen now watches every clip of a film once it's made and tells you which went wrong, so in the morning you know what to make again.
  - It looks for people who are missing, the wrong clothes, actions that didn't happen, the wrong place, time or style, odd bodies, faces or hands, and pictures that jump or break up.
  - Clips that are **worth a look** get an amber sign on the Storyboard and in Films. Tap it to see what's wrong, play the clip, and say **It's fine** or tick it to be **made again**.
  - Older clips can be checked too: **Film check** in a storyboard's menu or in a film.
  - Your clips are always saved before the checking starts. You can switch it off in the same place.
- **Build 197:** **Write me a story.** On the Story tab, type one line, such as "Bob and Jim rob an Edwardian bank", and Qwen writes the story for you, ready to be made into a film.
  - Tap the people from your library who should be in it, and they get their parts by themselves when the story is read.
  - Pick how long the film should be, from one to five minutes, and the story is written to fit.
  - **Change the story** has it written again your way: "make it funnier", "give it a sad ending". It works on your own stories too, up to 1500 words, and you can undo it.
  - Name one of the ready-made time periods in your line and the whole film is set in it.
  - "Bob" and "Mr. Bob" are now taken for the same person.
- **Build 188:** **Finishing touches for your films.** A new button on every film, in Films, Storyboard and Story:
  - **A title at the start.** The first line is the big one, and more lines go under it.
  - **Credits at the end.** Tap **Put in who's in it** and your cast is filled in, with who they play.
  - **Fades between scenes.** Scenes go to black and come back. A scene that carries straight on from the one before isn't faded, so it stays one shot.
  - **Music through the whole film.** Pick a piece of music from your phone. It starts again if it's shorter than the film, and fades away at the end. You set how loud the music and the clips are.
  - Change them whenever you like: your clips stay as they are, and the film is put together again.
- **Build 180:** An Edwardian card among the ready-made time periods.
- **Build 179:** **Set your clips and films in another time.** New indigo cards under Where, each with an hourglass: 20 ready-made periods from the Stone Age to the far future, which you can edit, and you can make your own or just type a year. A period works together with a style, such as the 1920s in Claymation. Clothes you choose always win; otherwise people are dressed for the time. On the Storyboard one period goes on every scene, and changing it in one scene asks whether to change the whole film or only that scene, for a flashback. In Story, the app spots when your story is set, and you can choose another time under Who's who.
- **Build 177:** **Turn a story into a film as long as you like.** On the Story tab, once your people have their parts, the app asks **how long the film should be** and says how many clips that takes: two minutes is 14 clips of 8 or 9 seconds.
  - The story is split into that many clips, with the most important moments picked when there isn't time for them all, and more time taken over each when there is. What people say stays in the story's own words, with lesser lines left out when time is short.
  - Look the scenes over first if you like. The button that starts it says how many clips it's going to make, and the finished clips are joined into one film.
  - It also tells you who has nobody to play them yet, and which lengths suit your story.
  - **Change the length** on the Scenes page lays it out again. Scenes you've already made clips of stay in Storyboard.
  - **As long as it needs** is the way it worked before, chapter by chapter, every moment or just the highlights.
  - Fixed: speech that the model put among the actions is now spoken, instead of being acted out.
- **Build 172:** **Films: make the next scene right there.** Open a film and tap **Next scene**, or hold any clip to make what comes after it.
  - The people, their outfits, the place and the look of that clip are already on the board, as far as the clip says who's in it. Drag on what they do next.
  - **Bring in somebody new:** drag a face on, and H3 is told they come into view and join the others, before they do anything together. Tap "Ben comes in" if they were there all along.
  - The new clip starts from the last moment of the one before, movement and sound included. It works for clips you added yourself and for cut ones too, and the new clip gets the same shape.
  - The finished clip goes into the film by itself, in its place. Plan several scenes and they're made in one go.
  - **Make it again** on a clip made this way brings its cards back for another try, beside the old one.
- **Build 166:** **Your Gallery wherever you add a file, and Sort by.** Adding a picture or clip now shows your Gallery, with **Find by cards** to narrow it down.
  - It's there for pictures and clips on Create and Edit, people's photos, photo buttons, Watch, Films, and the older image and video screens. The file is used where it is on the server, without uploading it again. **Uploads** beside it shows what was there before, and your phone's own files are still the first tile.
  - **Sort by** newest, oldest or name, above Find by cards in the Gallery and beside it where you add a file. Newest and oldest follow the dates of the files on the server.
  - Files you delete on the server disappear from the Gallery at its next refresh. Pull down to refresh it straight away.
  - Fixed: a clip added to a film sometimes didn't show until the film was opened again.
- **Build 161:** **Who to?** Cards for things people do or say can be done to somebody: Bob pats Jim on the back.
  - Tap a card on the board, or make a new one, and pick who does it and who it's done to. The card shows both faces with an arrow between them.
  - Say "someone" in your words, or just write a name of somebody on the board: the app puts the right person in for H3. Speech can be said to somebody too.
  - Drop a card on whoever does it, then drop another face on the card for who it's done to.
  - Seven new ready-made cards: Pat on the back, Kiss on the cheek, Whispers in an ear, Arm around shoulders, Takes their hand, Gives a present and Points at someone.
- **Build 160:** **Find by cards is quick with a big Gallery.** Looking through older files for their cards was slow with thousands of them.
  - It reads several files at a time, fetches much less of each, and only writes down what's new, so the phone has far less to do.
  - Everything already read is kept, and it goes on where it stopped.
- **Build 157:** **Films, and carrying on from any frame.** Films has its own button in the Gallery, bottom right.
  - **Add clips** inside a film: tick as many videos from the gallery as you like, or pick them from the phone. Tap a clip to watch it, **hold it to carry on from where it ends** on the Create tab, with all your cards.
  - **Animate from here:** pause a video on any frame and tap it. That frame starts the next clip, and the part before it can go straight into a film with the rest cut off. The original video isn't touched, and **Use it all** in the film takes the cut back.
  - **Start from this picture is a real first frame now.** H3 gets the picture fixed in place as frame one, and is told so in its own words. Before, it was only mentioned in the prompt, and not even that if you had edited the prompt first. The clip takes the picture's shape too.
  - "Animate from here" and "Animate from the last frame" replace the older entries that did nearly the same.
- **Build 151:** **Find things in the Gallery by their cards.** Tap **Find by cards**, bottom left in the Gallery: pick female or male, then people by name, and what they wear, where they are, what they do, the camera, light, style and sounds. Each shows how many there are.
  - Pick two people to see only what they're in together, or add a place to narrow it further. The button then says what you picked, and the ✕ beside it shows everything again.
  - Every new picture and video carries its cards inside the file, so they're still known after a reinstall or on another phone. When you share a file, those names go along with it.
  - Older files are recognised where possible, from your people's photos and the words in the prompt. That happens while the Gallery is open, and the sheet says how many can be found.
  - Rename somebody in your library and the Gallery follows. It's all in the backup too.
  - Fixed: **Upscale / smooth** sent an empty job to the server. What it makes now keeps the cards of the original.
- **Build 146:** **Style cards.** Turn a whole video into a hand-drawn cartoon, Saturday cartoon, comic book, pencil sketch, storybook, watercolour, oil painting, 3D animated film, claymation, paper cut-out, puppets, pixel art, film noir, silent movie, 80s VHS or old Technicolor. They're under How on the Create and Edit tabs, in a row and a colour of their own, and you can make more with **New style**. Your library gets them by itself and keeps everything you made or changed.
  - With a drawn, painted or animated style, H3 is told to redraw the people and places from your photos so they stay recognisable, instead of keeping them exactly as photographed. That works for your own style cards too.
  - A clip or picture on the Edit tab is remade in the new style with the same people and movement, instead of being kept exactly as it is.
  - Fill in the details keeps the style you picked.
- **Build 136:** **Polish my description.** Type a rough description on a new card (or an old one) and tap **Polish my description**: the vision model turns it into a good one, made for that kind of card. Read it, change it, have it written again, or go back to your own words before saving.
  - Works for places, actions, clothes, camera, light, style, sounds and speech, and for the description of a person in your library, where the model looks at their photos too.
  - **Cards are in alphabetical order** everywhere you pick them, and a new card scrolls into view.
  - **Video length is in seconds.** Pick 10 seconds and the app works out the frames, the closest number the model can make.
- **Build 128:** **Clothes have their own row.** Under Who on the Create tab, outfits and hairstyles sit in a row of their own beneath the people, and each row scrolls by itself.
  - With more than six in a row, a magnifying glass shows them all at once and finds one by name. It works for places, actions and the other cards too.
- **Build 125:** **Every action counts.** Fill in the details now asks for each action on its own and checks that they all came back. One the model leaves out is put back in its place, in the plan's own words.
  - A new action that can go together with the one before it, such as walking and waving, or two people doing different things, starts as **at the same time**. Tap the switch between the cards to change it to **then**. Your choice stays.
  - The switch has arrows on it, so it's easier to spot.
- **Build 118:** **Longer, more specific descriptions from the vision model.** Hold a photo button to choose how much it writes: Short, Detailed (now the usual), Very detailed, or **Close-up**, three paragraphs about one single thing: shape and position, then surface and fine detail, then light and what's around it.
  - Say yourself how long ("in 2-3 paragraphs") and the app no longer argues with it. Before, it always added "one or two sentences" after your words.
  - The app asks for exact shades, shapes, textures and small details by itself. A photo button that gets a far too short answer asks once more on its own.
  - Watch has Short, Detailed and Very detailed too, for one video or the whole list.
- **Build 114:** **Stories, acted out.** The new **Story** tab turns a story you wrote into a film.
  - Paste it in, or open a .txt file. Any length: it's split into chapters and small scenes of one or two things each, so H3 never gets more than fits in a clip.
  - **Who's who** shows everybody it found in the story. Drag people from your library onto the characters they play, or tap one to change how they look or what they wear, or to say two of them are the same person. Whoever has no player is made up from how the story describes them.
  - **Scenes** lists what will be filmed and how long it gets, before anything is made. Cut a scene in two, join two, remove one, or tap it to change it with cards. Clips are as long as what happens and what's said in them.
  - Film one chapter, or leave them all running with **Film them all**, then join the chapters into one film.
  - **Every moment** films everything, **Just the highlights** makes a short version.
  - Somebody else can take over a part later: only the scenes they're in need making again.
  - It uses the model that watches your videos, so there's nothing new to download if Watch already works. Your stories are in your backups. "Tell a story" in the storyboard now brings you here.
- **Build 110:** **Characters with a wardrobe.** People in the Library now hold their outfits, hairstyles and voice. What you pick there is on them when you put them on your cards; tap them on the board to change it just for that video. Describe their voice, or add a recording for H3 to copy the sound of, used whenever they say something. Clothes on your cards can be kept: hold them, then **Keep in their wardrobe**. A clothes or hair card on the board still wins. Surprise me can dress people from their own wardrobes. All of it is in your backups.
- **Build 108:** **Video viewer: play/pause, mute and loop work,** and the controls are in the thumb's corner.
  - The buttons ignored any tap where the finger shifted even slightly, which is nearly every real tap.
  - The controls are one small see-through panel in the bottom right corner, with a slim slider over the buttons.
  - Save, share, delete and the rest stay out of the way: **hold the video** (or tap the three dots) to bring them up, tap the video to put them away. Pictures keep their bar.
  - Frame by frame (the two arrows beside play; hold one to keep going) and the slider now stay paused on the frame you pick, also after a video has played to its end.
- **Build 103:** **Surprise me.** The new button under your cards lets you tick people, clothes, places, actions, camera moves, looks and sounds, and makes up to 50 different mixes of them in one go. You see the list of mixes first, can mix again, or tap one to put it on your cards. Whatever you don't tick stays as it is on your cards. They all go into the server's queue at once, so the phone needn't stay on. For H3 videos and stills; what you ticked is remembered, and in your backups.
- **Build 98:** **Fill in the details.** Tap it under your cards and the model that watches your videos writes the whole scene out: place, movement, camera, light, style and sounds, looking at your pictures while it does. Nothing goes to H3 until you've read it: change what you like, then tap Generate, or **Undo the details** or go **Back to cards**. The people, speech, music and pictures you chose stay as they are. Works for H3 videos, stills and every storyboard scene, and needs no new download if Watch already works.
- **Build 97:** Storyboard: **pick the best take.** Tap **Takes** under a scene to make it 1, 2 or 4 more times. The takes play side by side; tap one to hear it, and **Use this one** puts it in the film. The others are kept, so you can switch back, and the scenes that carried on from a take come back with it. Takes are in backups. "Make it again" in a scene's menu is now "Takes".
- **Build 90:** Prompts made of cards or sections now follow MiniMax's own H3 guide: what to keep from each person, place, object and sound is spelled out, the style comes before the shot, the place and the people are described in the shot, and the kind of job and who is speaking are written the way H3 expects. The storyboard uses it too. The cards say what a thin scene could still use (tap it to go there), and "What H3 will be told" counts its words.
- **Build 85:** **Storyboard,** for longer films, under Create next to H3. Line up scenes, each with its own cards and pictures, and tap **Make the film**.
  - **Next scene** starts with the same people, place and look, so you only add what happens next. It carries on from the last moment of the scene before, movement and sound included. Change the place and it becomes a new shot; tap the link between two scenes to choose yourself.
  - The PC makes the scenes in one go, so the app can be closed. Back in the app the clips are fetched and joined, and the film is saved to Movies/ComfyChair.
  - Change a scene and only that scene, and any that carry on from it, are made again. Drag scenes to reorder them; hold one to play it, make it again or remove it. Scenes are 5 to 14 seconds. Keep as many storyboards as you like: they're in backups.
  - It uses Video's model and settings. Carrying on needs ComfyUI's MiniMaxH3AddGuide node; without it, make every scene a new shot.
- **Build 80:** On the H3 screens the Result box no longer lies over your pictures and cards: it's now a small button in the row with Still and Video, and the grey Source box is a "Cards" (or "Prompt") button in the same place. Tapping Still in Edit no longer jumps to Create.
- **Build 77:** **Edit the prompt the cards make:** tap the eye, then "Edit this prompt". The people, pictures and clips still go with it, and your version is kept if you go back to the cards. **People doing things together:** give the same action to two or more people and it's written as one thing they do at the same moment (hold the action to have them take turns instead). Between two actions, tap "then" to switch it to "at the same time".
- **Build 72:** Watch takes many videos at once. **Add videos** now has From gallery and From files, and the PC's videos can be ticked and added together. **Set how to watch them all** gives the whole list the same closeness and "Look hardest at" choices; finished videos are only watched again if you tick that. The list shows each video's choices.
- **Build 69:** Watch: "Look hardest at" takes your own choices. Tap **Add your own**, give it a short name and say what to look for; hold any of them, the ready-made ones too, to change or remove it. They're in backups.
- **Build 67:** **Prompts from cards, no typing.** Tabs along the top: **Create, Edit, Watch, Library, Gallery**, and settings behind the cog.
  - **Create** has places for images (n/9), videos (n/3) and sounds (n/3), and rows for Who, Where, What, How and Sounds. Drag faces and cards up from below, or tap them; drop an action, clothes or speech on a person and it's written as theirs. Hold something added and drag it to the bin, or hold and let go for a menu to remove it or what was dropped on it. The eye shows what H3 will be told; "Write it myself instead" brings back the typed prompt. The Images (SDXL, Flux and so on) and Other video screens are in Create too.
  - **Edit** changes a video, picture or GIF: Change it, Smooth it into one video (for GIFs made of cut-up pieces of a scene), or Carry it on.
  - **Library** holds people (now marked male or female) and cards to add, change and delete, the ready-made ones too. **Photo buttons** make cards out of pictures: drop a picture on Clothes, Hair, Place, Pose or Light and style and the PC describes just that; hold a button to change it, or make new ones.
  - **Watch** has videos and GIFs watched by the PC and written down as cards to change and use, one after another (overnight if you like), with three levels of closeness and watch again.
  - Watch and the photo buttons need ComfyUI from November 6, 2026 or later and qwen3.5_9b_w4a8_gptq.safetensors (7.3 GB) in models/text_encoders.
  - Backups include all of it.
- **Build 57:** **LoRA notes**: a note button on each LoRA in a chain to write what it really does; the note shows under the LoRA and under its name in the LoRA list. Backups now also keep LoRA notes, the prompt history and compositions, and every app setting.
- **Build 56:** On the H3 screens, the small result thumbnail stays in the corner of the Source view while a job is running or waiting, so one tap goes back to its progress.
- **Build 55:** GIFs can be added as **video references** on the H3 Video tab (and as the Edit video or a swapped video): the phone turns the GIF into a short MP4 clip (24 fps, no sound, up to 15 s) before it's used.
- **Build 54:** **Clear all** on the H3 Create screens (Still and Video): after a confirm, the prompt goes back to People / Scene / Actions and every reference (and the Edit item) is removed.
- **Build 53:** LoRA strength's − and + buttons now step by 0.1 instead of 10 (the slider and typing work as before).
- **Build 52:** **Whole-picture thumbnails**: H3 reference tiles, saved sets and People photos show the whole picture (fitted) instead of a square cut from its middle, so a cropped picture's thumbnail looks like the crop; People's round covers keep the top of the photo (faces).
- **Build 51:** **H3 Still leaves only the picture**: Still jobs no longer save a video at all (the clip's save steps are taken out of the job), just the ComfyChair-still PNG, which the screen shows and saves to the phone's Pictures as before.
- **Build 50:** Settings > About shows the mod's build number and which APK is installed: normal, Prime Video id (enhanced) or Netflix id (enhanced).
- **Build 49:** **H3 Still makes a picture**: the job now keeps one frame of H3's short clip and saves it on the server as a PNG (ComfyChair-still), so the gallery shows a picture instead of a ~2 second video; the screen shows that frame, without the clip's sound. **File info** is also in the reference preview on the H3 screens (tap a reference, then the icon at the top).
- **Build 48:** **File info** button in the viewer (next to Details): the file's name, resolution with its aspect ratio, megapixels, file size and format, and for a clip its length, frame rate, frame count, bitrate and whether it has sound. Each value can be copied.
- **Build 47:** **H3 Video from a prompt alone**: Video Create's Generate now works with no references, like Still's (H3 makes the video from text). Audio on its own still needs a picture or clip with it.
- **Build 46:** **Quiet in the background**: 30 seconds after the app leaves the screen (or a minute after its last running job finishes there), it closes its connection to ComfyUI and stops the gallery's 5-minute refresh, so it no longer keeps waking ComfyUI behind llama-swap. It connects again as soon as you open it. A job that's still running keeps the connection, so its notification still arrives.
- **Build 45:** **Small backups**: Create small backup keeps the pictures and clips (People photos, film clips, H3 references) on your ComfyUI server instead of in the file: each is sent once to the input folder's comfychair_backup subfolder, named by its content, and the backup only lists them. Restoring fetches them back and checks each one; anything the server no longer has is listed afterwards. Create full backup still puts everything in the file.
- **Build 44:** **Backups include the mod's data**: Settings > Backup and Restore now saves a .zip holding the usual backup plus People (with their photos), films (with their clips), the H3 Still and Video references and saved sets, the gallery's prompts, favourites and remembered items, and the H3 and llama-swap settings. Restoring one brings all of that back and restarts the app; it works between the normal, Prime Video and Netflix id builds and onto a new phone. Older .json backups still restore as before.
- **Build 43:** **Prompt library in sections** for H3: People, Scene, Actions, Dialogue, Camera, Lighting, Style, Sound and Music, each with ready-made examples. Tapping one adds it to the prompt (into its own section) instead of replacing it, and the library stays open so you can add several. New H3 prompts start as People / Scene / Actions. When you generate, the sections are laid out in MiniMax H3's own reference format (subject_definitions, detailed_description with [Shot 1], overall_soundscape, non_diegetic_music), which it follows much better than plain headings; Reuse turns them back into sections.
- **Build 42:** **Gallery order**: newest first by when each job ran (the server's history isn't always in that order, so older work could show up at the top). Remembered jobs the server has forgotten slot in by their time too, and files found only in the output folder are placed by their file order among the jobs around them.
- **Build 41:** **Gallery**: search by prompt, filter chips (All, Pictures, Videos, Favourites), and a heart in the selection bar to mark favourites (shown on their tiles). **Upscale / smooth** in the send menus of results and the viewer: a picture 2× or 4× (4x-UltraSharp), a clip 2×, smoothed (RIFE, twice the frames) or both, as a job on the server; a clip can go on to a film when it's done.
- **Build 39:** a **Runs** chip next to Seed queues several jobs with one tap on Generate (each gets a new seed while Seed is Random). **Reuse** on an H3 output's details (the info button) brings back its prompt, its seed (locked) and the references it was made from, on the H3 Still or Video screen.
- **Build 38:** the **queue** sheet (top right) starts with a **Server** card: GPU memory in use, what llama-swap has loaded (unload one or everything; set llama-swap's address with the pencil, default port 5800), **Wake ComfyUI** and **Free ComfyUI memory**. A **notification** tells you when your job finishes or fails while the app is in the background (Android asks once for permission).
- **Build 37:** every release now carries all three APKs: **normal**, **Prime Video id** and **Netflix id**, named so you can tell them apart. Each one updates from its own APK.
- **Build 36:** release notes now say which app id each APK uses; README has a table of the normal, Netflix and Prime Video APKs.
- **Build 35:** the enhanced APK now borrows **Amazon Prime Video's** app id instead of Netflix's (Netflix is built into some phones and can't be removed, which blocks the install). Uninstall the real Prime Video app before installing it.
- **Build 34:** each release now also has **ComfyChair-mod-N-enhanced.apk**, which installs under Netflix's app id so the phone's video smoothing/sharpening may treat it as Netflix. It can't be installed next to the real Netflix app, and it's a separate install from the normal mod (move settings with Settings > Backup and Restore). Each one updates from its own APK.
- **Build 33:** new videos are saved at the top of ComfyUI's output folder (ComfyChair_video_…, no longer in output/video), so the Gallery can always find them. The Gallery keeps small copies of its thumbnails on the phone (except in memory-only storage mode), so scrolling back or reopening it doesn't fetch every picture and whole video again.
- **Build 32:** groundwork for an extra "enhanced" APK that installs under another app's id, so a phone's video enhancer treats the app as one of its supported video apps. The in-app updater keeps each version on its own APK. No enhanced APK is built until an id is chosen.
- **Build 31:** the **Gallery** also shows the pictures and videos sitting in the server's **output** folder that no job lists, so older work comes back. ComfyUI only lists the top of that folder, not subfolders such as video/. Deleting one of these hides it in the app; the file stays on the server. The kept gallery now also shows while the server is asleep.
- **Build 30:** H3 **Still > Create** can now run from the prompt alone: type what you want and Generate, no images needed. Add images or People when you want it based on them.
- **Build 29:** H3 Create: **Sets** saves your current references and prompt under a name, and loads them back later (loading replaces what's there). **Swap**: tap a reference and choose *Swap <Picture N> for another file* to put a different image, video or audio clip in the same place. It keeps its tag, so the prompt stays as it is.
- **Build 28:** H3 Edit polish: the small Source picture at the top shows the picture or clip you're editing (not your Create references), and "Put <Picture 1> in the prompt" in its preview now really adds the tag.
- **Build 27:** the send menus on results and in the viewer now point at the H3 sections: **Edit in H3** (a picture goes to Still > Edit, a clip to Video > Edit), **Add to H3 still**, and **Add to H3 video** / **Last frame to H3 video** (the old "to Refs" actions). **Films** moved from Video > Create to Video > Edit.
- **Build 26:** H3 **Still** and **Video** each get a **Create | Edit** switch. **Create** makes new pictures or clips from references and People. **Edit** works on one picture or clip you choose (gallery, server or phone): describe the change in the prompt and Generate. Still Edit also has crop/erase, save and add to a person; Video Edit has Films and continue from the last frame.
- **Build 25:** a new **H3** tab in the bottom bar for MiniMax H3, with a **Still | Video** switch. **Still** makes single pictures from reference images and People (each job saves a still to Pictures/ComfyChair); **Video** is the former Refs screen, which leaves the Video tab. Still and Video keep their own references, prompts and results.
- **Build 24:** the **Gallery keeps your earlier results** when ComfyUI restarts or goes to sleep (ComfyUI forgets its job history then, but the files are still in its output folder). Deleting from the gallery removes them for good. Refs: the old width×height box is gone from the bottom bar; the shape is still set in the options sheet (Aspect width/height).
- **Build 23:** on Refs, the **Size** chip now changes the video's resolution (the MiniMax H3 workflow sets it from megapixels) and shows the resolution you'll get, e.g. 480×864. Width and height moved to a separate **Aspect** chip, because there they only set the shape.
- **Build 22:** another fix for the video preview's **play/pause** and **sound** buttons: they no longer ignore taps while the player thinks it's still loading, and a player that stopped or hit a playback error starts again when you tap play.
- **Build 21:** the built-in **MiniMax H3** workflow is back on the Refs tab (it went missing in the update to v0.10.1).
- **Build 20:** tapping an image in Refs now also offers **Save to gallery** and **Add to person** (an existing person or a new one), so a cropped or erased image can go straight into the People library.
- **Build 19:** signed with a new private key (the old public one is removed from the repository). Installing it needs one uninstall of earlier builds: back up first in Settings > Backup and Restore. Later builds update in place again.
- **Build 18:** the mod's screens (People, Films, Still image, image editor, updates, Refs) are translated into German, Spanish, French, Polish and Chinese.
- **Build 17:** **People** photos can come from the server's Input folder as well as the device (several device photos at once). Each person can have a short **description**, and adding a person writes their name, all their image tags, a note that the images are the same person, and the description into the prompt, e.g. *Anna (Picture 1, Picture 2, Picture 3 tags): the same person in each of these images, a woman in her thirties with curly red hair.* Also brought up to date with upstream **v0.10.1**: prompt templates you can wrap around your words, more reference image slots for image editing, faster gallery thumbnails, new icons, a smaller and quicker app (code shrinking), open-source licenses page and many fixes. Everything from the mod builds is carried over. Builds can now be signed with a private key kept in the repository's secrets instead of the public one.
- **Build 13:** the code now lives directly in the repository (no more patch file). **Films** join in the background with a progress bar (closing the sheet no longer stops it), and clips that share a format are joined without re-encoding. **Refs** are kept across restarts, and removing a reference (or muting a video's sound) renumbers the tags in your prompt to match. **Still image** turns off frame interpolation and upscaling for the job by itself, and each still job is recognised by its file name, so queued jobs can't mix up. **People** photos can be cropped or erased too, and new ones are stored as smaller JPEGs.
- **Build 12:** **Edit image** on any image in Refs (the crop button on its card), from the device or the server: **Crop** keeps a box of it, **Erase** paints over parts you don't want used (they turn white). Camera photos added to Refs or People now come in upright (EXIF orientation, from upstream v0.10.1).
- **Build 10:** the video player writes what happens on each button tap to the Debug log (Settings), to track down the unresponsive controls. Also fixed the video controls (play/pause, sound, frame steps) doing nothing when a video doesn't report its length, which kept the player in its loading state.
- **Build 8:** **Save this frame**: a camera button in the full-screen viewer (gallery and results) and a menu entry on the video preview save the frame on screen to Pictures/ComfyChair. **Still image** switch on Refs: makes a short clip (39 frames) and saves its middle frame as a picture.
- **Build 6:** Refs shows how many slots are used under each button (Images 1/9, Videos 0/3, Audio 0/3). Tapping a person in the People library now lets you choose which of their photos to add; the first ones that fit are picked for you.
- **Build 5:** every build is now signed with the same key (`signing/debug.keystore`) and has a higher version code, so new APKs install over the old one. Installing build 5 needs one last uninstall of builds 2–4.
- **Build 4:** **Films**: "Add to film" on any video, a Films sheet to reorder clips and join them into one video saved to Movies/ComfyChair. **In-app updates**: the app checks Releases on start and offers newer builds.
- **Build 3:** **People library** on the Refs screen: save people with several photos, and one tap adds them to Refs and their tags to the prompt.
- **Build 2:** Refs can pick images and videos **from the server's input folder** as well as the device. **Add to Refs**, **Last frame to Refs** and **This frame to Refs** send actions.

### Earlier (DEV-MalletteS mod builds)
Reference to Video (MiniMax H3), upscale and frame interpolation settings, ComfyUI server log, prompt history and the H3 prompt builder, relaxed workflow imports, GGUF support. Details under Features below.

## Features

### Reference to Video (MiniMax H3 ref2va)
A new **Refs** option on the Video tab, beside Text, Image and Video.
- Add up to **9 images**, **3 videos** and **3 audio clips** as references.
- Images and videos can come **from the device or from the server's input folder** (the same picker as Image to Video). Server files are used by name, nothing is uploaded again.
- Each reference shows its prompt tag (`<Picture N>`, `<Video N>`, `<Audio N>`). Tap one to add its tag to the prompt. MiniMax H3 ignores references the prompt doesn't name.
- A video's soundtrack can be kept or muted. Kept soundtracks are numbered as `<Audio N>` before standalone clips, the same order ComfyUI uses.
- **Send to Refs:** any image result gets **Add to Refs**, and any video gets **Last frame to Refs** (and **This frame to Refs** in the viewer), to carry a shot on with MiniMax H3.
- **People library:** the **People** button saves people by name, each with several photos (angles, expressions). Tap a person to add their photos to Refs and `Name (<Picture 1> <Picture 2>)` to the prompt. Kept across restarts.
- When you generate, the references are uploaded and wired into the workflow's `MiniMaxH3ReferenceToVideo` node (ComfyUI core).
- Photos are scaled to a 2048 px short edge before upload, the most the model uses. Videos are trimmed to their first 15 seconds.
- **Megapixels slider** (0.01–1.00, 0.4 balanced). Width and height set only the aspect ratio.
- Comes with a bundled **MiniMax H3** workflow. Select the REF2VA diffusion model in it.

### Films
- **Add to film** on any video result (and in the viewer) adds the clip to a film project. Make a new film or pick one.
- The **Films** button on the Refs screen lists your films. Open one to play, reorder or remove clips, then **Join and save video** to put them together into one MP4 in Movies/ComfyChair (done on the phone with Media3 Transformer).
- Films and their clips are kept in the app, so you can come back and add more later.

### Updates
- On start, the app checks this repository's newest GitHub release. If it's a newer build, it offers to download it and opens Android's installer (you confirm the install).

### Upscale and frame interpolation
These are settings in the bundled Reference to Video workflow and in the included Image to Video workflow.
- **Frame rate:** MiniMax H3 renders at 24 fps. Setting 48 doubles it with frame interpolation, 72 triples it, and 24 turns interpolation off. Other values snap to a multiple of 24, so the sound stays in sync.
- **Smooth every new clip** (Settings > Generation): twice the frames for every video of every workflow, on top of the frame rate that is set.
- **Interpolation model:** a dropdown listing the files in `models/frame_interpolation` (RIFE or FILM). It uses ComfyUI core's `FrameInterpolate` node, not the RIFE VFI custom node.
- **Upscale:** an on/off toggle plus an **Upscale model** dropdown listing `models/upscale_models` (e.g. 4x-UltraSharp). It's followed by **Scale after upscale** (0.5 after a 4x model = 2x overall).

### ComfyUI server log
Settings → Data → **ComfyUI server log** shows the server's console live: model loading, each sampling step with its progress bar, warnings and errors. You can follow, pause, filter, copy and share it.

### Prompts
- **History:** every prompt you submit is kept, from every screen (up to 200, newest first). You can search it, reuse a prompt, or remove one.
- **MiniMax H3 prompt builder:**
  - **References mode:** six sections (subjects, summary, retention, detailed description, soundscape, music).
  - **Text/image mode:** description, soundscape and music.
  - The builder assembles these into H3's structured prompt layout. If the current prompt already uses that layout, it opens with the sections filled in.
- **Library import/export:** Settings → Backup → Prompt library. This moves all your saved prompts as one JSON file.

### Imports no longer blocked by missing nodes
- Nodes your server doesn't have are removed, along with any inputs wired to them. Each removal is listed in the import notes, and the workflow editor can save the result.
- Workflows with subgraphs still use the original blocking dialog.

### GGUF support
- `Unet*` loaders such as `UnetLoaderGGUF` are recognized when detecting the workflow type.
- The UNET and CLIP model lists also include GGUF files.
- When you submit, choosing a `.gguf` file switches the loader node to its GGUF version (UNET, CLIP, Dual/Triple/Quadruple CLIP), and choosing a regular file switches it back. This needs ComfyUI-GGUF on the server.

## Requirements
- A ComfyUI version with the MiniMax H3, frame interpolation and logic (switch) nodes
- Frame interpolation and upscale models in their model folders, if you use them
- ComfyUI-GGUF, only for GGUF models

## Known limits
- Some audio formats (e.g. `.ogg`/`.opus` voice messages) may be rejected by ComfyUI. Use mp3 or wav instead.
- Reference to Video works only with the core ComfyUI node, not with custom director nodes such as DaSiWa's.
- At least one image or video reference is required. Audio alone won't generate.
- The server log reads ComfyUI's `/internal/logs/raw` endpoint, which ComfyUI marks as internal to its own frontend. A future server update could change it.
- Upscaling every frame with a 4x model needs a lot of memory.

## Status
Experimental.
- **Builds and runs:** the import and GGUF changes, and a first version of Reference to Video.
- **Not yet confirmed in a build:** the slider, server log, prompt history, prompt builder and import/export.

## Install
1. Download the newest APK from **Releases**. Every push builds one automatically (or run **Actions → Build modded APK → Run workflow**).
2. After that, the app offers new builds itself when it starts.

The app ID is `sh.hnet.comfychair.mod`, so it installs alongside the original. Builds are signed with the key in `signing/`, so newer builds install over older ones.

## License
Same as upstream (see `LICENSE`). 

Sharpen uses the Upscale CNN x2 networks (VL and M) of [Anime4K](https://github.com/bloc97/Anime4K) (MIT, Copyright (c) 2019-2021 bloc97), taught further on photos from [Open Images](https://storage.googleapis.com/openimages/web/index.html) (CC BY 2.0), and RCAS from AMD FidelityFX Super Resolution 1.0 (MIT, Copyright (c) 2021 Advanced Micro Devices, Inc.).

# <img src="metadata/en-US/icon.png" width="42"/> ComfyChair

An unofficial, native Android UI for [ComfyUI](https://github.com/comfyanonymous/ComfyUI).

**Current version**: v0.9.6

[<img src="https://raw.githubusercontent.com/rubenpgrady/get-it-on-github/refs/heads/main/get-it-on-github.png"
    alt="Get it on GitHub"
    height="80">](https://github.com/legal-hkr/comfychair/releases/latest)
[<img src="https://f-droid.org/badge/get-it-on.png"
    alt="Get it on F-Droid"
    height="80">](https://f-droid.org/packages/sh.hnet.comfychair)

## Overview

ComfyChair provides a streamlined mobile interface for interacting with ComfyUI servers, allowing you to generate and manage AI images and videos directly from your Android device. The app communicates with your ComfyUI server via its API, bringing the power of node-based AI generation to your mobile workflow.

**Note**: This is an independent, community-developed project and is not officially affiliated with or endorsed by the ComfyUI team.

## Screenshots

<img src="metadata/en-US/images/phoneScreenshots/1.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/2.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/3.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/4.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/5.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/6.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/7.png" width="200"/> <img src="metadata/en-US/images/phoneScreenshots/8.png" width="200"/>

## Features

### General

- **Material 3 Expressive design**: Image, Video, Gallery and Settings tabs, each generation screen keeping its own state; Back retraces every step with the predictive back animation; tapping the selected tab again shows it as when first opened (Gallery and Settings back at their top, Image and Video on their Text source)
- **First start**: A short welcome offers to add a server or restore a backup; restored servers that need a password or token say so, and Connect opens their form to save and connect
- **Multi-server support**: Save and manage multiple ComfyUI server connections with per-server settings and optional auto-login
- **Server connection**: Connect to remote or local ComfyUI servers over HTTPS or HTTP, with HTTPS tried first
- **Certificate trust**: Certificates trusted by Android are accepted as usual; self-signed or private-CA certificates are accepted after you confirm their SHA-256 fingerprint, and from then on only that certificate is accepted for the server. A server that used HTTPS is never switched to unencrypted HTTP without asking
- **Authentication**: HTTP Basic Auth, API key/Bearer token, and browser-based SSO sign-in for servers behind reverse proxies
- **Offline mode**: Browse what is stored on the device without a network connection, offered automatically when the server can't be reached
- **Queue**: Submit several jobs without waiting. A chip in the top bar counts your jobs and other clients' jobs apart; the queue sheet lists your running and waiting jobs with cancel, move to front and remove, shows other clients' jobs with their prompt and position (without changing them), and can clear the queue
- **Dual workflow support**:
  - **Checkpoint mode**: Traditional CheckpointLoaderSimple workflows
  - **UNET mode**: Modern diffusion workflows (Flux, Z-Image, etc.) with separate UNET, VAE, and CLIP model selection
- **LoRA chain support**:
  - Add up to 5 LoRAs per chain with individual strength from -100 to 100 (coarse stepper plus fine slider)
  - Text to Image and Image to Image: Separate LoRA chains for Checkpoint and UNET modes
  - Video workflows: Separate High Noise and Low Noise LoRA chains
  - LoRAs are dynamically injected into workflows at generation time, including workflows with non-core model loaders such as GGUF
- **Prompt Library**:
  - Save prompts as reusable presets with custom names and tags
  - Search by name, prompt text or tags, with Favorites and the most used tags as filters under the search field and the match shown in bold
- **What's new**: This version's release notes under Settings -> About, and a one-time notice after an update
- **License**: The full GPL-3.0 text under Settings -> About, readable offline
- **Errors**: Every error appears as a snackbar; Show opens the whole error (the node that failed with the server's message and traceback, the inputs a server refused, the reason a connection failed) to read or copy
- **Localization**: Available in English (default), German, French, Polish, Spanish, and Chinese with per-app language selection
- **Native Android experience**: Built with Kotlin and Jetpack Compose with Material Design 3

### Generation

- **One layout for every mode**: the preview on top, a dock with the prompt, the workflow chip and parameter chips below it, and the Generate button
- **Prompt editor**: Tapping the prompt opens a full-screen editor with Positive and Negative tabs, the prompt library and its own Generate button
- **Parameter chips**: Seed, steps, size or megapixels, length and scale one tap away, with the same controls as the options sheet
- **Number fields**: − and + step along the values the workflow's node allows; from a mistyped value they go to the nearest allowed one
- **Options sheet**: Only the fields the workflow uses, in sections (workflow, quick, sampling, LoRA, models); large workflows get collapsible sections
- **Generate button**: Generate, or add to the front of the queue and cancel your running job from its menu
- **Progress**: A status card on the preview shows the step and elapsed time, with live preview images when the server sends them
- **Results**: Jobs with several results get a pager with a thumbnail strip; videos play inline, muted, with a play/pause and time control and a sound toggle; one menu on the result saves, shares, shows details and sends it to another screen as its source: an image to edit or animate, a video to edit in Video to Video, or its last frame to animate on from where it ends
- **Text to Image** and **Text to Video**: From a prompt, with High Noise / Low Noise UNET and LoRA selection for video
- **Sources**: The source button opens a sheet: from the device, or an image or video already in the server's input folder (newest first, with thumbnails and video lengths), which is used without uploading it again; a source the server already has is never uploaded twice
- **Image to Image**:
  - Two modes: **Editing** (transformation, with its own prompt and up to 2 reference images) and **Inpainting** (mask-based, with a mask editor with adjustable brush size and feathered edges)
  - The source and the result swap through a picture-in-picture thumbnail; the source has its own toolbar (replace, remove, mask tools)
- **Image to Video**: Animate a still image with adjustable length and frame rate
- **Video to Video**: Restyle, restore or upscale a video, from your files or from a result (up to 100 MB, kept like the results: in memory only by default); the source video plays in the preview and swaps with the result
- **Video length**: Checked against the frame grid of the workflow's own nodes (e.g. 4n+1 for Wan, 17n+5 for MiniMax H3), with no upper limit of the app's own
- **Validation feedback**: The inputs ComfyUI refused, and a warning when it skips outputs instead of silently delivering an incomplete result

### Media

- **Gallery**:
  - All generated images and videos in an adaptive grid with a collapsing top bar and pull to refresh; videos show their length
  - Select items with a long press for saving, sharing or deleting them together; the other results of the selected jobs are marked, as the server deletes whole jobs
- **Media viewer**:
  - Opens out of the tile or preview and returns into it; swipe down or use predictive back to close
  - Swipe between items, pinch to zoom, double tap to switch between fit and fill, single tap to hide the controls
  - Save, share, use as source (images, videos, and a video's frame shown or its last frame), details (generation parameters such as prompt, model, seed and steps) and delete
  - Videos play with sound, on a playback card with a seek slider the picture follows as you drag it, frame-by-frame stepping, play/pause, sound and a remembered loop toggle; it hides while a video plays and comes back when it ends
- **Undo**: Every deletion of media can be undone for a few seconds before it reaches the server
- **Media management**: Save to device gallery (Pictures/ComfyChair or Movies/ComfyChair) or share
- **Media storage**: Generated media is kept in memory only by default and never written to the device; optionally it can be saved on exit or stored on the device. In memory-only mode the app is also hidden from the recents screen preview

### Workflows

- **Workflow editor** in four modes: Graph (read-only, from a workflow's page), Node values (from the options sheet), Edit structure (your own workflows and new ones) and Map fields (import)
- **Node graph**:
  - Nodes and connections in ComfyUI's colors, adapted to the app's light and dark themes, with Bezier curves or Hermite splines
  - Zoomed out below about 40 %, nodes become blocks with their titles; tap one to zoom in to it
  - The selected node's connections are emphasized while the others recede
  - Notes and group labels lie above the wires; group areas are frosted glass, with other wires passing under them
  - Bypassed nodes look switched off, with a Bypassed badge on their title bar
  - Opens fitted into the free area of the screen, laid out for its proportions
- **Node values**: A bottom sheet with every editable input of a node (numeric steppers with range hints, switches, image previews, values linked from other nodes leading to their source, the inputs the generation screen fills in), its changed values marked and resettable one by one or all at once
- **Node management**:
  - Add nodes via a node browser: ComfyUI's own categories and extension packs as a tree (open folders stay pinned at the top) or every node by name; the search ranks matches by name, and deprecated and experimental nodes are marked
  - Delete, duplicate, bypass and rename nodes; clean up disconnected nodes
  - Tap any socket for its menu: Connect (compatible sockets are ringed while a connection waits), Add a node (the node browser filtered by compatible types) or Disconnect
  - Values (numbers, text, true/false) take links of their type, as in ComfyUI, and become values again when disconnected
  - Lists (sampler, scheduler, model names and the like) take links too, as ComfyUI's server accepts them: another node's list with the same options, any list for lists declared as COMBO, a switch or a wildcard output; text and numbers can't feed a list
  - A switch (If/Else Switch) takes any type and passes on the type that reaches it; nodes from API-format files show the sockets the file leaves out
  - With TalkBack, a node's sockets and a pending connection's targets are available as actions
  - Organize nodes into groups and add notes with Markdown support; groups are laid out apart like nodes
- **Subgraphs**: Kept as in ComfyUI, one definition shared by all its copies
  - A copy is a frame with an Open button; inside, the subgraph's Inputs and Outputs strips, and Back goes up a level
  - Make a subgraph of a selection, unpack one, rename it or a single copy, and add, rename or remove its inputs and outputs; a value or list linked inside to the Inputs strip becomes an input whose value the copy shows
  - Show, hide and order the values a copy shows, as ComfyUI's promoted values
- **Field mapping**: When importing, the app's fields are assigned one at a time on a card, with a list of all fields; several fields can come from one node; no field is required except the source image for image workflows, and workflows without a prompt (e.g. upscalers) are supported
- **Custom fields**: Any node value, inside subgraphs too, can become a named field of its own: shown in a Custom section of the options sheet with the control of its type and the node's range, checked before Generate and remembered per workflow; one field can fill several values. Built-in fields can be renamed for a workflow
- **Workflow management**:
  - Create workflows from scratch, import a file, or import a workflow saved on the ComfyUI server (Workflow › Save) from a searchable list
  - Supported formats:
    - ComfyUI (import/export) - the format of ComfyUI's Workflow › Save, with layout, groups, notes and subgraphs; widget values are read as ComfyUI lays them out, dynamic inputs and extensions' named values included; an export carries the values last used with the workflow, without the positive prompt
    - ComfyUI API (import/export) - workflow format used by the ComfyUI API
    - ComfyChair JSON (import/export) - preserves field mappings and app settings
  - A list of workflows with filters and a switch for each, so the generation screens offer only the ones you use; each workflow's page shows its graph and description
  - Prompts can be mapped to primitive String nodes, so one prompt can feed several text encoders
  - Video to Video workflows read the source with ComfyUI's LoadVideo or VideoHelperSuite's Load Video. VideoHelperSuite's node fails on a video without sound when its audio output is connected; LoadVideo with Get Video Components handles such videos
  - Built-in templates include SD, SDXL, Flux, HiDream, Qwen Image (generation and editing), Z-Image, Krea-2 (generation, editing, identity editing and LanPaint inpainting), SeedVR2 image and video upscaling, Wan 2.2, LTX-2 and MiniMax H3 (text, image and video to video with sound, full and Turbo LoRA)
  - Dynamic parameter constraints based on workflow node definitions; each workflow remembers its own generation settings

### Settings

- **Server**: ComfyUI, OS, Python and PyTorch versions, RAM and VRAM meters, freeing memory and unloading models, clearing the history
- **App**: Connection, generation, media and privacy, language and workflow editor pages; changes apply at once, without restarting the app
- **Data**: Backup and restore of the configuration (connections, workflow values, custom workflows, saved prompts; passwords and tokens are not included), also offered on the first start, clearing the cache, the debug log, and restoring the app to its installed state while keeping the servers

## Requirements

- Android 13 (API level 33) or higher
- Access to a running ComfyUI server instance
- Network connectivity to reach your ComfyUI server

## Development setup

### Prerequisites

1. **Android Studio** (latest stable version recommended)
2. **JDK 11** or higher
3. **Android SDK** with API level 36

### Building the project

1. Clone the repository:
   ```bash
   git clone https://github.com/legal-hkr/comfychair.git
   cd comfychair
   ```

2. Set up your local environment:
   - Ensure `JAVA_HOME` is set to your JDK installation
   - Configure Android SDK path in `local.properties`

3. Build the app:
   ```bash
   ./gradlew assembleDebug
   ```

4. Run on device/emulator:
   ```bash
   ./gradlew installDebug
   ```

### Running tests

```bash
# Unit tests
./gradlew test

# Instrumented tests (requires device/emulator)
./gradlew connectedAndroidTest
```

## Configuration

To connect to your ComfyUI server, you'll need:
- ComfyUI server URL (e.g., `http(s)://192.168.1.100:8188`)
- Network access between your Android device and the ComfyUI server

## Tech stack

- **Language**: Kotlin 2.2.10
- **Min SDK**: Android 13 (API 33)
- **Target SDK**: Android 16 (API 36)
- **UI Framework**: Jetpack Compose with Material Design 3 (including Expressive components)
- **Video Playback**: Media3 ExoPlayer
- **Architecture**: MVVM with ViewModels and StateFlow
- **Navigation**: Jetpack Compose Navigation
- **Build system**: Gradle with Kotlin DSL

## Contributing

This project follows standard Android development practices:
- Kotlin coding conventions
- Jetpack Compose best practices
- Material Design 3 guidelines
- MVVM architecture pattern

## License

[GPL-3.0](https://www.gnu.org/licenses/gpl-3.0.en.html)

## Acknowledgments

- [ComfyUI](https://github.com/comfyanonymous/ComfyUI) - The powerful node-based UI this app interfaces with
- [Claude](https://claude.ai) by Anthropic - AI assistant that provided valuable support during the development process, helping with code implementation, architecture decisions, and documentation

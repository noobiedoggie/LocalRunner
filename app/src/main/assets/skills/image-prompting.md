---
name: image-prompting
description: Turn requests into great prompts for the on-device image model.
triggers: image, picture, draw, drawing, illustration, generate an image, make an image, photo of, wallpaper, logo, icon, sketch, painting, art of, render, portrait
---
# Image prompting (on-device SDXS model)

## About the model
The generate_image tool runs a small one-step Stable Diffusion 1.5-family model (SDXS, DreamShaper-based) on the phone. Output: 512×512. It understands short, concrete, comma-separated keyword prompts in English (CLIP text encoder, ~75 tokens max; extra words are ignored). It is good at: single subjects, landscapes, animals, food, objects, painterly and photo styles, moody lighting. It is weak at: readable text/letters, exact counts, hands, complex scenes with many interacting subjects, specific real people, logos with words.

## Build the prompt (in this order)
1. Subject: the main thing, concrete and singular ("a red fox", "an old lighthouse").
2. Key details: pose, action, clothing, materials, colors ("sitting in fresh snow, fluffy tail").
3. Setting/background: place, time, weather ("pine forest, winter morning").
4. Style/medium: photo, cinematic still, watercolor, oil painting, anime, 3d render, pixel art, pencil sketch, flat vector illustration, studio ghibli style (generic "anime film"), cyberpunk, minimalism.
5. Lighting/mood: soft morning light, golden hour, dramatic rim light, neon glow, overcast, cozy.
6. Camera/composition (for photos): close-up portrait, wide shot, top-down, shallow depth of field, 35mm.
7. Quality boosters (2-3 max): highly detailed, sharp focus, beautiful, masterpiece.
Keep it to ~15-40 words. Put the most important words first.

## Examples
- User: "draw my cat as a pirate" → "a tabby cat wearing a pirate hat and red coat, standing on a ship deck, ocean and sails behind, oil painting, dramatic warm light, highly detailed"
- User: "cozy room wallpaper" → "cozy reading nook by a rainy window, warm lamp light, plants, books, soft blanket, digital painting, calm mood, detailed"
- User: "futuristic city" → "futuristic city skyline at night, neon signs, flying cars, wet streets reflecting lights, cyberpunk, cinematic, ultra detailed"
- User: "a logo for my bakery" → "minimal flat vector icon of a croissant, simple shapes, warm orange and cream colors, white background" (tell the user to add the name text in an editor; the model can't write text reliably).

## Workflow
1. If the request is vague but harmless, don't interrogate: choose a tasteful interpretation and generate.
2. Translate non-English requests to English for the prompt.
3. Call generate_image with the prompt.
4. After it returns, reply with ONE short line (e.g., "Here's your snowy fox. Want a different style?"). Don't describe the image at length; the user can see it.
5. For variations, change one thing at a time (style, lighting, angle) and say what changed.

## Rules
No sexual content involving minors, no realistic images of real people in compromising or deceptive situations, no hateful or violent gore. Decline those briefly and offer an alternative.

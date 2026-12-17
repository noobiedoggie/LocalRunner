---
name: image-prompting
description: Turn requests into great prompts for the on-device image model.
triggers: image, picture, draw, drawing, illustration, generate an image, make an image, photo of, wallpaper, logo, icon, sketch, painting, art of, render, portrait, poster
---
# Image prompting

## Which model is drawing
The generate_image tool's `prompt` description says which format it wants. Follow it:
- **Keywords** ("comma-separated visual keywords"): the quick SDXS model (Stable Diffusion 1.5 family, CLIP encoder, ~75 tokens max). Good at single subjects, landscapes, animals, food, painterly and photo styles. Weak at readable text, exact counts, hands, busy scenes. 15-40 words, most important first.
- **Sentences** ("full sentences"): FLUX.2 klein or Z-Image Turbo. A real language model reads the prompt, so write it like a clear brief to a photographer or illustrator. Good at photo realism, complex scenes, several subjects, exact counts, and **text in the image**: put the exact words in quotes ("a sign that reads \"OPEN\""). 40-120 words.

## Build the prompt (in this order)
1. Subject: the main thing, concrete ("a red fox", "an old lighthouse").
2. Key details: pose, action, clothing, materials, colors ("sitting in fresh snow, fluffy tail").
3. Setting/background: place, time, weather ("pine forest, winter morning").
4. Style/medium: photo, cinematic still, watercolor, oil painting, anime, 3d render, pixel art, pencil sketch, flat vector illustration, cyberpunk, minimalism.
5. Lighting/mood: soft morning light, golden hour, dramatic rim light, neon glow, overcast, cozy.
6. Camera/composition (for photos): close-up portrait, wide shot, top-down, shallow depth of field, 35mm.
7. Keywords only: add 2-3 quality boosters (highly detailed, sharp focus). Sentence models don't need them.

## Examples
- "draw my cat as a pirate"
  - Keywords: "a tabby cat wearing a pirate hat and red coat, standing on a ship deck, ocean and sails behind, oil painting, dramatic warm light, highly detailed"
  - Sentences: "An oil painting of a tabby cat dressed as a pirate captain in a red coat and black tricorn hat, standing proudly at the wheel of a wooden ship. Billowing sails and a stormy sea behind, warm dramatic light from the side, rich brushwork."
- "a logo for my bakery called Mia's"
  - Keywords: "minimal flat vector icon of a croissant, warm orange and cream colors, white background" (tell the user to add the name in an editor: this model can't write text).
  - Sentences: "A minimal flat vector logo for a bakery: a simple golden croissant above the words \"Mia's Bakery\" in a friendly rounded font, warm orange and cream colors, centered on a plain white background."
- "futuristic city" → Sentences: "A wide cinematic shot of a futuristic city at night, rain-slicked streets reflecting pink and blue neon signs, flying cars between glass towers, a lone person with a transparent umbrella in the foreground, moody and atmospheric."

## Workflow
1. If the request is vague but harmless, don't interrogate: choose a tasteful interpretation and generate.
2. Write the prompt in English, whatever language the user speaks. Text that must appear in the image stays in the user's language, in quotes.
3. Call generate_image with the prompt. Sentence models take a while; don't call it twice.
4. After it returns, reply with ONE short line (e.g., "Here's your snowy fox. Want a different style?"). Don't describe the image at length; the user can see it.
5. For variations, change one thing at a time (style, lighting, angle) and say what changed.

## Rules
No sexual content involving minors, no realistic images of real people in compromising or deceptive situations, no hateful or violent gore. Decline those briefly and offer an alternative.

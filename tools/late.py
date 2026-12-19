"""Build an isolated, no-Flow Overworld fixture for the HDR split experiment."""

import argparse
import shutil
from pathlib import Path

import numpy as np
from PIL import Image


def fixture(source, destination, negative):
    shutil.copytree(source, destination)
    root = destination / 'shaders'
    dimensions = root / 'dimensions'
    wrappers = root / 'world0'
    original = dimensions / 'composite11.fsh'
    text = original.read_text()
    combine = 'col = (mix(col, bloom, VL_abs) + bloom * lightScat) * exposure.rgb;'
    tone = '#ifndef USE_ACES_COLORSPACE_APPROXIMATION'
    assert text.count(combine) == text.count(tone) == 1
    original.write_text(text.replace('DRAWBUFFERS:7 ', 'DRAWBUFFERS:702 ')
                        .replace(combine, 'gl_FragData[1] = vec4(col, VL_abs);\n' + combine)
                        .replace(tone, 'gl_FragData[2] = vec4(col, 1.0);\n' + tone))
    head = text[:text.index('void main()')]
    head += 'uniform sampler2D colortex0;\nuniform sampler2D colortex2;\nvoid main() {\n'
    vignette = text[text.index('float vignette'):text.index('vec3 col = texture2D(colortex5')]
    gather = text[text.index('vec3 col = texture2D(colortex5'):text.index('#ifdef MOON_SHADER', text.index('float vignette'))]
    light = text[text.index('vec2 clampedRes'):text.index('vec4 fogGuide')]
    rods = text[text.index('#ifdef AUTO_EXPOSURE'):text.index('VL_abs = clamp')]
    curve = text[text.index('#ifdef AETHER_SHADER', text.index(combine)):text.index('#endif\n\t#ifdef RF_FLOW_STREAKS', text.index(combine))]
    end = text[text.index(tone):text.index('#if DOF_QUALITY == 5')]
    for index, target in [(13, 8), (14, 9), (15, 1)]:
        body = head + f'/* DRAWBUFFERS:{target} */\n'
        if index == 13:
            body += 'vec3 col = texture2D(colortex2, texcoord).rgb;\n'
        else:
            body += vignette + ('vec3 col = texture2D(colortex0, texcoord).rgb;\n' if index == 14 else gather)
            body += light + rods + 'float VL_abs = texture2D(colortex0, texcoord).a;\n'
            if negative:
                body += 'bloom = vec3(0.0);\n' if index == 14 else 'col = texture2D(colortex5, texcoord).rgb;\n'
            body += combine + '\n' + curve
        body += end + '\n}\n'
        (dimensions / f'probe{index}.fsh').write_text(body)
        wrapper = (wrappers / 'composite12.fsh').read_text().replace('composite11', f'probe{index}')
        (wrappers / f'composite{index}.fsh').write_text(wrapper)
        shutil.copyfile(wrappers / 'composite12.vsh', wrappers / f'composite{index}.vsh')
    (wrappers / 'final.fsh').write_text('''#version 120
varying vec2 texcoord;
uniform sampler2D colortex7, colortex8, colortex9, colortex1;
float errorAt(sampler2D image) {
    vec3 delta = abs(texture2D(colortex7,texcoord).rgb - texture2D(image,texcoord).rgb);
    return max(max(delta.r,delta.g),delta.b);
}
void main() {
    gl_FragData[0] = vec4(16.0 * vec3(errorAt(colortex8),errorAt(colortex9),errorAt(colortex1)),1.0);
}
''')


def score(path, negative):
    pixels = np.asarray(Image.open(path).convert('RGB'), dtype=float) / 16
    height, width = pixels.shape[:2]
    region = pixels[height // 10:height * 2 // 3, width // 10:width * 9 // 10]
    for channel, label in enumerate(('tone', 'cached', 'gather')):
        values = region[:, :, channel]
        print(f'{label} mean={values.mean():.4f} p99={np.percentile(values, 99):.3f} clipped={(values >= 15.9).mean():.3%}')
        if negative and label != 'tone':
            assert values.mean() > 1, label
        else:
            assert values.mean() < .55 and np.percentile(values, 99) <= 1.1, label


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('path', type=Path)
    parser.add_argument('--copy-from', type=Path)
    parser.add_argument('--negative', action='store_true')
    args = parser.parse_args()
    if args.copy_from:
        fixture(args.copy_from, args.path, args.negative)
    else:
        score(args.path, args.negative)

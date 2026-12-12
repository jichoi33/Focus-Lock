// Rebuild the checked-in WebP illustrations with Node.js, Inkscape and ImageMagick.
// Run "node tools/completion-art.mjs" at the project root. Android builds use only the assets.
import { execFileSync } from 'node:child_process';
import { writeFileSync } from 'node:fs';

const fill = color => color.startsWith('#') || color === 'none' ? color : 'url(#' + color + ')';
const path = (d, color, opacity = 1) => `<path d="${d}" fill="${fill(color)}" opacity="${opacity}"/>`;
const circle = (x, y, r, color, opacity = 1) =>
  `<circle cx="${x}" cy="${y}" r="${r}" fill="${fill(color)}" opacity="${opacity}"/>`;
const line = (d, color, width, opacity = 1) =>
  `<path d="${d}" stroke="${fill(color)}" stroke-width="${width}" opacity="${opacity}" stroke-linecap="round" fill="none"/>`;
const group = (transform, elements) => `<g transform="${transform}">${elements}</g>`;
const repeat = (count, draw) => Array.from({length: count}, (_, i) => draw(i)).join('');
const stops = colors => colors.map((color, i) =>
  `<stop offset="${i / (colors.length - 1)}" stop-color="${color.slice(0, 7)}" stop-opacity="${color.slice(8) || 1}"/>`).join('');
const gradient = (id, colors, x2 = 0) =>
  `<linearGradient id="${id}" x2="${x2}" y2="1">${stops(colors)}</linearGradient>`;
const radial = (id, colors) => `<radialGradient id="${id}">${stops(colors)}</radialGradient>`;
const star = (x, y, size, color = '#fffde1') => group(`translate(${x} ${y}) scale(${size})`,
  path('M0 -1 Q.07 -.08 .83 0 Q.07 .08 0 1 Q-.07 .08 -.83 0 Q-.07 -.08 0 -1', color));
const rays = (x, y, count) => group(`translate(${x} ${y})`, repeat(count, i =>
  group(`rotate(${i * 360 / count})`, path('M0 0 L-10 -260 H10 Z', '#fff8cd', .16))));

function mountains(level) {
  const skies = [
    ['#638ac9','#ffd6b7','#ffb075'], ['#4468b9','#ffa097','#ffe18c'],
    ['#4142a3','#ed798d','#ffd079'], ['#273187','#d368a3','#ffbd6b'],
    ['#201c68','#9854af','#ff907e'], ['#111f60','#4d4bb2','#ff90a4'],
    ['#132051','#3060a3','#84e5cb'], ['#1f1051','#4c4bb7','#fb8aa5']
  ];
  const sunX = 198, sunY = 152 - level * 8;
  const summit = 151 - level * 8;
  let art = '<defs>' + gradient('sky', skies[level]) +
    gradient('rock', ['#7976cf','#323887','#152258']) +
    gradient('ice', ['#fffdda','#ffbc9a','#a278d3']) +
    gradient('lake', ['#8ee3ef','#3b8dc6','#12326f']) +
    gradient('aurora', ['#60fff4:0','#60fff4:.84','#c2f9eb:0'], .32) + '</defs>';
  art += path('M0 0H320V190H0Z','sky');
  if (level >= 5) {
    art += path('M32 118C98 40 140 126 223 16L95 0Z','aurora',.8);
    art += path('M92 119C171 58 195 107 252 46L220 6Z','aurora',.65);
  }
  art += circle(sunX,sunY,97,'glow');
  if (level >= 2) art += rays(sunX, sunY, 18);
  art += circle(sunX,sunY,19 + level,'sun');
  art += line('M61 132h36m-17 -5h44m82 4h32m-13 6h37', '#fff9e3', 1.5, .65);
  if (level >= 1) art += path('M30 190L84 128 107 151 142 118 180 171 230 132 290 190Z','#7565ad',.73);
  if (level >= 3) art += path('M28 200L93 145 126 168 166 183 221 145 293 202Z','#48418e');
  if (level >= 4) art += repeat(level * 2, i => star(77 + i * 47 % 163, 52 + i * 29 % 56, i % 3 === 0 ? 4.4 : 2));
  art += group(`translate(151 ${summit}) scale(1 ${(211 - summit) / 110})`,
    path('M-111 110L-54 52 -38 48 0 0 27 36 34 40 58 74 72 77 111 110Z','rock') +
    path('M-111 110L-54 52 -38 48 0 0 -12 42 -31 62 -26 65 -72 110Z','ice') +
    path('M0 0L27 36 34 40 58 74 29 51 8 47 11 33Z','#4b51a2') +
    path('M0 0L-12 42 -31 62 -56 110 -23 90 -13 64 -3 56 2 23Z','#8687cb') +
    path('M0 0L-38 48 -25 40 -24 46 -10 29 -6 39 0 25 11 37 8 24 26 35Z','#fff7ea') +
    path('M0 0L11 22 8 24 26 35Z','#bbc4fa') +
    path('M-54 52L-72 82 -38 48Z','#fff3d6'));
  if (level >= 3) {
    art += line(`M151 ${summit}v-23`,'#fff3cc',2.1) +
      group(`translate(152 ${summit-23})`,path('M0 0Q7 -3 14 0T26 0L21 6 25 12Q17 14 12 11T0 12Z','gold'));
  }
  art += path('M0 153Q85 167 143 209Q245 145 320 172V244H0Z','#30316e');
  art += path('M0 201Q143 195 320 201V320H0Z','lake');
  art += path('M82 199H223L181 207 193 210 165 212 177 215 161 219 158 229 150 230 147 220 128 218 141 215 121 212 130 209Z','#d7d1fd',.4);
  art += line('M111 204h41m-4 7h25m-40 11h20m-6 13h13m-4 7h11', '#ddfcff',1.35,.74);
  art += repeat(8, i => line(`M${175+i*13%37} ${202+i*6}h${25-i*2}`, '#fffde5',1.6,.86));
  for (const side of [1,-1]) {
    let shore = path('M0 159Q77 177 126 212L85 216Q115 228 145 248L121 290H0Z','#142859');
    if (level >= 1) shore += repeat(10, i => {
      const h = (14 + (i * 17 + side * 4) % 25) * (1 - i / 14);
      return group(`translate(${50+7*i} ${187+2.6*i}) scale(${h/30})`,
        path('M0 -30L-6 -16 -3 -17 -8 -9 -5 -10 -11 1 10 1 5 -10 8 -9 3 -17 6 -16Z','#142859'));
    });
    art += group(side === 1 ? '' : 'translate(320 -6) scale(-1 1)', shore);
  }
  if (level >= 6) art += star(113,91,10) + star(91,110,4);
  return art;
}

function petal(angle, size, color) {
  return group(`rotate(${angle}) scale(${size})`,
    path('M0 3C-12 -3 -27 -22 0 -59C27 -22 12 -3 0 3Z',color) +
    path('M0 1Q-12 -25 0 -59C27 -22 12 -3 0 1Z','#ffffff',.19) +
    line('M0 0Q-3 -22 0 -43', '#fffad4', 1, .45));
}

function bloom(x, y, scale, layers) {
  let flower = repeat(8, i => petal(i * 45, 1, 'peach'));
  if (layers >= 2) flower += repeat(8, i => petal(22.5 + i * 45, .74, 'rose'));
  if (layers >= 3) flower += repeat(8, i => petal(i * 45, .5, 'silk'));
  flower += circle(0,0,13,'gold') + circle(-2,-3,7,'sun');
  flower += repeat(12, i => group(`rotate(${i * 30})`,circle(0,-14,1.65,'#fff2bc')));
  return group(`translate(${x} ${y}) scale(${scale})`,flower);
}

function garden(level) {
  const skies = [
    ['#31887d','#a6e2b0','#fcdd88'], ['#226f78','#7cc8aa','#fae597'],
    ['#155977','#57afa7','#fed99b'], ['#234786','#5cb9a1','#ffe693'],
    ['#2a3582','#778ab9','#ffcaad'], ['#361d71','#b76fad','#ffc07d'],
    ['#25206c','#855ac4','#ffac8f'], ['#21134e','#7657bb','#ff90a1']
  ];
  let art = '<defs>' + gradient('sky', skies[level]) +
    gradient('leaf',['#f8f7a7','#4ed7a1','#047571'],.25) +
    gradient('peach',['#fffdd8','#ffa982','#ca396e']) +
    gradient('rose',['#ffc6e1','#ff6697','#b21f64']) +
    gradient('silk',['#fffdef','#ffd692','#ff878b']) + '</defs>';
  const top = [164,151,139,129,126,123,121,119][level];
  art += path('M0 0H320V320H0Z','sky') + circle(160,top,118,'glow',.68);
  if (level >= 3) art += rays(160,top,22);
  art += circle(214,93,15,'sun',level < 2 ? .85 : .24);
  art += path('M0 167Q97 125 236 224L0 300Z','#4aa798') +
    path('M330 163Q246 135 45 234L321 317Z','#26848a') +
    path('M0 173Q89 181 163 222Q230 167 320 188V318H0Z','#145568') +
    path('M0 204Q90 193 160 237Q234 194 320 207V318H0Z','#193962');
  if (level >= 1) art += repeat(level * 3, i =>
    circle(65 + i*37%190,69+i*61%118,i%3+1,'#fff8d3',.69));
  art += line(`M160 277Q171 201 160 ${top}`,'#f9eba1',4);
  for (const side of [1,-1]) {
    let foliage = petal(64,1,'leaf') + petal(32,.8,'leaf');
    if (level >= 1) foliage += group('translate(0 21)',petal(75,1.23,'leaf')+petal(44,.89,'leaf'));
    if (level >= 2) foliage += group('translate(0 39)',petal(80,1.1,'leaf')+petal(55,.8,'leaf'));
    art += group(`translate(162 ${side===1 ? 192:202}) scale(${side} 1)`,foliage);
    if (level >= 5) {
      art += line(`M160 242Q${160+side*42} 189 ${160+side*64} 173`, '#fce4a1', 2);
      art += bloom(160 + side*64,173 + side*6, .36 + (level - 5)*.065, 2);
    }
  }
  if (level < 2) {
    art += group(`translate(160 ${top+2})`,petal(-49,.89,'leaf') + petal(42,.78,'leaf'));
    if (level === 1) art += group('translate(160 145)',petal(0,.74,'peach')+petal(24,.56,'rose')+petal(-24,.56,'rose'));
  } else art += bloom(160,top,.72 + (level-2)*.071,level-1);
  if (level >= 6) art += bloom(132,224,.31,1) + bloom(186,224,.31,1);
  if (level === 7) art += bloom(91,128,.23,1) + bloom(229,128,.23,1);
  art += path('M78 266Q150 215 257 256V292H78Z','#104055');
  art += path('M105 268Q180 218 233 259V290H105Z','#12324f');
  art += repeat(5+level, i => circle(95+i*31%133,225+i*19%31,1.4,'#f8e492', .86));
  return art;
}

function medal(mode, level) {
  const rim = level < 2 ? ['#f5fcff','#c7dff0','#718ec2','#dbeeff'] :
    level < 4 ? ['#ffffff','#8cdadb','#9687e0','#fff0c0'] : ['#ffffda','#ffc457','#a55532','#fff4b4'];
  let frame = circle(160,166,121,'shadow') + circle(160,160,116,'rim') + circle(160,160,112,'#fff7df');
  frame += '<g clip-path="url(#scene)">' + (mode === 'hard' ? mountains(level) : garden(level)) + '</g>';
  if (level >= 4) {
    for (const side of [1,-1]) {
      const count = level - 1;
      const arc = (-15 - 12 * (count - 1)) * Math.PI / 180;
      const stem = line(`M182 278 A120 120 0 0 0 ${160-120*Math.sin(arc)} ${160+120*Math.cos(arc)}`, '#efa03d', 1.5);
      const garland = stem + repeat(count, i => group(`rotate(${-15 + i * -12} 160 160)`,
        path('M160 280Q170 286 188 277Q182 292 160 280Z','gold') +
        path('M160 281Q166 293 184 299Q181 285 160 281Z','gold')));
      frame += group(side === 1 ? '' : 'translate(320 0) scale(-1 1)',garland);
    }
  }
  if (level >= 5) frame += star(160,45,16,'gold') + star(160,45,7);
  if (level >= 6) frame += star(134,42,7,'gold') + star(186,42,7,'gold');
  if (level === 7) frame += repeat(17, i => group(`rotate(${(i-8)*8} 160 160)`,
    path('M158 34L160 '+(i%2 ? '21' : '10')+' 162 34Z','gold')));
  return `<svg xmlns="http://www.w3.org/2000/svg" width="320" height="320" viewBox="0 0 320 320">
    <defs><clipPath id="scene"><circle cx="160" cy="160" r="109"/></clipPath>
    ${gradient('rim',rim,.55)}
    ${gradient('gold',['#fffcc0','#ffcd48','#e27e27'],.45)}
    ${gradient('sun',['#fffef1','#ffeb80'])}
    ${radial('glow',['#fff38a','#ffe69c:0'])}
    ${radial('shadow',['#261d5b:.28','#261d5b:.22','#261d5b:.18','#261d5b:0'])}
    </defs>${frame}</svg>`;
}

for (const mode of ['hard','soft']) {
  for (let i = 0; i < 8; i++) {
    const svg = medal(mode, i);
    const png = execFileSync('inkscape', ['--pipe', '--export-type=png', '--export-width=960', '--export-filename=-'],
      {input: svg, maxBuffer: 8 * 1024 * 1024});
    const webp = execFileSync('magick', ['png:-', '-resize', '640x640', '-quality', '94', 'webp:-'], {input: png});
    writeFileSync(`app/src/main/res/drawable-nodpi/celebration_${mode}_${i}.webp`, webp);
  }
}

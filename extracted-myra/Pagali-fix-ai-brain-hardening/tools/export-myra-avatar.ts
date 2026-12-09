import { mkdirSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { buildHuman } from '../src/core/human';
import { DEFAULT_PARAMS, PRESETS } from '../src/core/params';
import { nodeLibrary } from './node-assets';
import { planExport, runExport } from '../src/export';

const outputDir = resolve(process.argv[2] ?? '../myra-avatar-output');
mkdirSync(outputDir, { recursive: true });

const preset = PRESETS['The Female Executive'];
if (!preset) throw new Error('Expected MakeHuman-based female executive preset was not found.');

const lib = await nodeLibrary();
const params = {
  ...DEFAULT_PARAMS,
  ...preset,
  name: 'MYRA',
  seed: 20261209,
  gender: 0,
  age: 0.52,
  detail: 'medium' as const,
  rig: 'game' as const,
  faceBones: true,
  restPose: 'A' as const,
  animations: true,
  faceShapes: true,
  speechShapes: true,
  expression: 'neutral' as const,
  vehicle: 'none' as const,
  weapon: 'none' as const,
};

const character = await buildHuman(lib, params);
if (!character.rig) throw new Error('Generated MYRA character has no skeleton.');
if (character.rig.bones.length < 60) throw new Error(`Expected articulated game rig; found ${character.rig.bones.length} bones.`);
if (!character.face) throw new Error('Generated MYRA character has no facial rig data.');

const plan = planExport(character, {
  mode: 'animated',
  format: 'glb',
  clips: ['idle', 'wave', 'talk'],
  packaging: 'embedded',
  clipMesh: false,
  rootMotion: false,
  loopSuffix: false,
  weaponFile: 'held',
  vehicleFile: false,
});
const result = await runExport(lib, character, plan);
if (!result.name.toLowerCase().endsWith('.glb') || result.data.length < 100_000) {
  throw new Error(`Generated avatar GLB failed basic validation: ${result.name}, ${result.data.length} bytes`);
}
writeFileSync(join(outputDir, 'myra_avatar.glb'), result.data);
console.log(`Generated ${result.name}: ${result.data.length} bytes; rig=${character.rig.bones.length} bones; clips=idle,wave,talk; face and speech shapes enabled.`);

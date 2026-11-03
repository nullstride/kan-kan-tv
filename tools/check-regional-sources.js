// SPDX-License-Identifier: MIT
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const root = path.resolve(__dirname, '..');
const assets = path.join(root, 'app/src/main/assets');
const directory = path.join(assets, 'regional');
const catalog = JSON.parse(fs.readFileSync(path.join(directory, 'catalog.json'), 'utf8'));
const beijing = {
  'bj-unicom-iptv.m3u': '7200e219807f4c638140f735c5bbb329e9586ad634a3efea9c0f4033018b0375',
  'bj-unicom-iptv-all.m3u': '59fae409ad598e8330018d1d4c893db425fd315fa88cd9209de3a675f6cec2b0',
  'bj-mobile-iptv.m3u': 'c53bc4f6f883b62c7f65598792426884f342a0b366de3e11a5a22967eb52d721',
  'bj-mobile-iptv-all.m3u': 'dbe258c4ab408a801912a729f623d360a6a5a4685d6176a1251b605b243ce7ba',
  'bj-telecom-iptv.m3u': 'a0f76d2386d887cfb733c236423860babb1594f90274a01be65957de8e2f95e7'
};
assert.equal(catalog.schema, 1);
assert.equal(catalog.regions.length, 31);
assert.deepEqual(catalog.beijingAssets, beijing, 'Beijing snapshot changed');
for (const [file, hash] of Object.entries(beijing)) {
  assert.equal(crypto.createHash('sha256').update(fs.readFileSync(path.join(assets, file))).digest('hex'), hash, file);
}
assert.equal(catalog.sources.china.revision, '4d81a4ae4c0608202d5f53120f3c6e137b4ae573');
assert.equal(catalog.sources.dazui.revision, 'e2c4e42154a6726e76efad43188a61c6a61f11a8');
const ids = new Set(); const expectedFiles = new Set(['catalog.json']);
let profiles = 0, channels = 0, routes = 0;
for (const region of catalog.regions) {
  assert.match(region.id, /^[a-z]+$/);
  assert.ok(!ids.has(region.id)); ids.add(region.id);
  assert.deepEqual(region.operators.map(p => p.provider), [0, 1, 2]);
  for (const profile of region.operators) {
    assert.ok(profile.channels >= 0 && profile.routes >= profile.channels);
    if (!profile.channels) { assert.equal(profile.asset, ''); continue; }
    profiles++; channels += profile.channels; routes += profile.routes;
    if (region.id === 'beijing') continue;
    const relative = `${region.id}/${profile.id}.json`;
    assert.equal(profile.asset, `regional/${relative}`);
    assert.match(profile.id, /^(unicom|mobile|telecom)$/);
    expectedFiles.add(relative);
    const content = JSON.parse(fs.readFileSync(path.join(directory, relative), 'utf8'));
    assert.equal(content.channels.length, profile.channels, relative);
    const targets = new Set(); let routeCount = 0;
    for (const channel of content.channels) {
      assert.ok(channel.name && channel.group && channel.urls.length > 0);
      for (const address of channel.urls) {
        const url = new URL(address);
        assert.ok(['http:', 'https:', 'rtsp:', 'rtp:', 'udp:'].includes(url.protocol));
        assert.ok(!url.username && !url.password && !url.search && !url.hash, relative);
        assert.doesNotMatch(address, /[\s<>*{}]|accountinfo|hms_devid/i, relative);
        const target = address.replace(/^(rtp|udp):/, 'multicast:');
        assert.ok(!targets.has(target), `Duplicate target: ${relative}`);
        targets.add(target); routeCount++;
      }
    }
    assert.equal(routeCount, profile.routes, relative);
  }
}
function walk(dir, prefix = '') {
  return fs.readdirSync(dir, {withFileTypes: true}).flatMap(item => {
    const relative = prefix + item.name;
    return item.isDirectory() ? walk(path.join(dir, item.name), relative + '/') : [relative];
  });
}
assert.deepEqual(walk(directory).sort(), [...expectedFiles].sort(), 'Unindexed regional files');
for (const input of catalog.inputs) {
  assert.match(input.path, /^(Multicast|Unicast|m3u)\//);
  assert.ok(!input.path.includes('..') && !path.isAbsolute(input.path));
  assert.match(input.sha256, /^[a-f0-9]{64}$/);
}
console.log(`Regional sources verified: ${profiles} profiles, ${channels} channels, ${routes} routes; Beijing unchanged.`);

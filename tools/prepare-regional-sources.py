#!/usr/bin/env python3
"""Build an offline, credential-free channel-fact snapshot; never runs upstream code."""
import argparse
import hashlib
import ipaddress
import json
import re
import subprocess
import tempfile
from collections import Counter, OrderedDict
from pathlib import Path
from urllib.parse import unquote, urlsplit, urlunsplit

ROOT = Path(__file__).resolve().parents[1]
SOURCES = {
    'china': ('xisohi/CHINA-IPTV', '4d81a4ae4c0608202d5f53120f3c6e137b4ae573'),
    'dazui': ('imDazui/Tvlist-awesome-m3u-m3u8', 'e2c4e42154a6726e76efad43188a61c6a61f11a8'),
}
REGIONS = [('beijing','北京'),('tianjin','天津'),('hebei','河北'),('shanxi','山西'),
 ('neimenggu','内蒙古'),('liaoning','辽宁'),('jilin','吉林'),('heilongjiang','黑龙江'),
 ('shanghai','上海'),('jiangsu','江苏'),('zhejiang','浙江'),('anhui','安徽'),('fujian','福建'),
 ('jiangxi','江西'),('shandong','山东'),('henan','河南'),('hubei','湖北'),('hunan','湖南'),
 ('guangdong','广东'),('guangxi','广西'),('hainan','海南'),('chongqing','重庆'),('sichuan','四川'),
 ('guizhou','贵州'),('yunnan','云南'),('xizang','西藏'),('shaanxi','陕西'),('gansu','甘肃'),
 ('qinghai','青海'),('ningxia','宁夏'),('xinjiang','新疆')]
OPERATORS = [('unicom','联通'),('mobile','移动'),('telecom','电信')]
BEIJING = ['bj-unicom-iptv.m3u','bj-unicom-iptv-all.m3u','bj-mobile-iptv.m3u',
           'bj-mobile-iptv-all.m3u','bj-telecom-iptv.m3u']
CORRECTED_PATHS = {
 'm3u/广东电信iptv.m3u': 'm3u/广东电信IPTV.m3u',
 'm3u/江苏移动IPTV.m3u': 'm3u/江苏移动iptv.m3u',
 'm3u/吉林电信IPTV组播.m3u': 'm3u/吉林电信IPTVrtp.m3u',
}
SCHEME = r'(?:https?|rtp|udp|igmp|rtsp)://'


def channel_key(name):
    """Conservative aliases: never conflate plus, 4K/8K, HDR, Europe or America."""
    value = name.upper().replace('⁺', '+').replace('＋', '+')
    flags = ''.join('_'+x for x in ['4K','8K','HDR'] if x in value)
    value = re.sub(r'\[(?:\d+|高清|标清|超清|HD|SD)\]|【(?:高清|标清|超清|HD|SD)】', '', value)
    value = re.sub(r'(?:高清|标清|超清|HD|SD)$', '', value).strip()
    compact = re.sub(r'[\s\-（）()【】\[\]]+', '', value)
    cctv = re.fullmatch(r'CCTV(\d+)(\+)?(综合|财经|综艺|中文国际|体育|体育赛事|电影|国防军事|军事农业|农业农村|纪录|电视剧|科教|戏曲|社会与法|新闻|少儿|音乐|奥林匹克)?', compact)
    if cctv:
        return 'CCTV'+cctv[1]+(cctv[2] or '')+flags
    return compact+flags


def safe_url(raw):
    url = raw.strip().strip('"\'')
    if re.search(r'[\s<>*{}]|账号|密码|端口|组播转发|你的|本地IP', unquote(url), re.I):
        return None, 'placeholder'
    try:
        parsed = urlsplit(url)
        if parsed.query or parsed.fragment or parsed.username or parsed.password:
            return None, 'credentials_or_query'
        if re.search(r'(?:accountinfo|token|password|secret|signature|auth_key|hms_devid)[=/]', unquote(url), re.I):
            return None, 'credentials_or_query'
        direct = re.match(r'^(rtp|udp|igmp)://', url, re.I)
        wrapped = re.search(r'/(rtp|udp|igmp)/(\d+\.\d+\.\d+\.\d+):(\d+)/?$', parsed.path or '', re.I)
        if direct or wrapped:
            match = re.search(r'(\d+\.\d+\.\d+\.\d+):(\d+)', url) if direct else wrapped
            if not match: return None, 'invalid'
            ip, port = (match[1],match[2]) if direct else (match[2],match[3])
            address = ipaddress.ip_address(ip)
            if not address.is_multicast or not 0 < int(port) <= 65535: return None, 'invalid'
            protocol = (direct[1] if direct else wrapped[1]).lower()
            if protocol == 'igmp': protocol = 'udp'
            return protocol+'://'+str(address)+':'+str(int(port)), None
        if parsed.scheme.lower() not in ['http','https','rtsp'] or not parsed.hostname:
            return None, 'invalid'
        host = parsed.hostname
        if parsed.port is not None and not 0 < parsed.port <= 65535: return None, 'invalid'
        if host.lower() in ['localhost','ip','host','0.0.0.0'] or 'x.x' in host.lower(): return None, 'placeholder'
        if re.fullmatch(r'[\d.]+',host): ipaddress.ip_address(host)
        elif ':' not in host and ('.' not in host or not host.isascii()): return None, 'placeholder'
        return urlunsplit((parsed.scheme.lower(),parsed.netloc.lower(),parsed.path,'','')), None
    except ValueError:
        return None, 'invalid'


def target(url):
    return re.sub(r'^(?:rtp|udp)://', 'multicast://', url)


def entries(text):
    name = ''; group = '其他频道'
    for line in text.splitlines():
        line = line.strip().lstrip('\ufeff')
        if line.startswith('#EXTINF:'):
            name = line.rsplit(',',1)[-1].strip()
            match = re.search(r'group-title="([^"]*)"',line)
            if match: group = match[1].split(';')[0] or '其他频道'
            continue
        if not line or line.startswith('#'): continue
        if ',#genre#' in line:
            group = line.split(',',1)[0].strip() or '其他频道'; continue
        if re.match('^'+SCHEME,line,re.I): candidate = line
        elif ',' in line: name,candidate = line.split(',',1)
        else: continue
        if not re.match('^'+SCHEME,candidate.strip(),re.I): continue
        for url in re.split(r'#(?='+SCHEME+')',candidate.strip(),flags=re.I):
            yield name.strip(),group,url


def tracked(repository):
    raw = subprocess.check_output(['git','ls-tree','-rz','HEAD'],cwd=repository)
    out = {}
    for row in raw.split(b'\0'):
        if row:
            meta,name=row.split(b'\t',1); out[name.decode()] = meta.split()[2].decode()
    return out


def read_file(repository,path,tree):
    blob = (repository/path).read_bytes()
    digest = hashlib.sha1(b'blob '+str(len(blob)).encode()+b'\0'+blob).hexdigest()
    if digest != tree[path]: raise ValueError('Input differs from pinned snapshot: '+path)
    for encoding in (['utf-16'] if blob.startswith((b'\xff\xfe', b'\xfe\xff')) else ['utf-8-sig','gb18030']):
        try: return blob,blob.decode(encoding)
        except UnicodeError: pass
    raise ValueError('Unsupported text encoding: '+path)


def identify_file(path):
    region = next((key for key,name in REGIONS if name in path),None)
    if region is None:
        region = next((value for key,value in [('内蒙','neimenggu'),('大连','liaoning'),('成都','sichuan'),('杭州','zhejiang'),('武汉','hubei')] if key in path),None)
    operator = next((key for key,name in OPERATORS if name in path),None)
    return region,operator


def generate(china,dazui,out):
    paths={}; inputs=[]; corrections=[]; excluded=Counter(); sources={}; profiles={}
    for source,repository in [('china',china),('dazui',dazui)]:
        repo,revision=SOURCES[source]
        actual=subprocess.check_output(['git','rev-parse','HEAD'],cwd=repository,text=True).strip()
        if actual!=revision: raise ValueError('Snapshot mismatch: '+repo)
        tree=tracked(repository); sources[source]={'repository':repo,'revision':revision}
        if source=='china':
            paths[source]=[(f'{kind}/{region}/{operator}.txt',region,operator)
                for region,_ in REGIONS if region!='beijing' for operator,_ in OPERATORS
                for kind in ['Multicast','Unicast'] if f'{kind}/{region}/{operator}.txt' in tree]
        else:
            _,readme=read_file(repository,'README.md',tree)
            linked=re.findall(r'https://raw\.githubusercontent\.com/imDazui/Tvlist-awesome-m3u-m3u8/[^/]+/(m3u/[^\s)"<>]+)',readme)
            seen=set(); selected=[]
            for original in linked:
                original=unquote(original); path=CORRECTED_PATHS.get(original,original)
                if path!=original: corrections.append({'from':original,'to':path})
                if path in seen: continue
                seen.add(path)
                region,operator=identify_file(path)
                if not region or region=='beijing' or not operator: continue
                if path not in tree: excluded['missing_region_file']+=1; continue
                selected.append((path,region,operator))
            paths[source]=selected
        for path,region,operator in paths[source]:
            blob,text=read_file(repository,path,tree)
            inputs.append({'source':source,'path':path,'sha256':hashlib.sha256(blob).hexdigest()})
            profile=profiles.setdefault((region,operator),{'channels':OrderedDict(),'targets':set()})
            for name,group,raw in entries(text):
                if not name or re.fullmatch(r'[\d.:/]+',name): excluded['unlabelled']+=1; continue
                url,reason=safe_url(raw)
                if reason: excluded[reason]+=1; continue
                key=target(url)
                if key in profile['targets']: excluded['duplicate_target']+=1; continue
                profile['targets'].add(key)
                identity=channel_key(name)
                channel=profile['channels'].setdefault(identity,{'name':name,'group':group,'urls':[]})
                channel['urls'].append(url)
    manifest={'schema':1,'sources':sources,'regions':[],'inputs':inputs,'correctedReferences':corrections,'excluded':dict(sorted(excluded.items())),
              'beijingAssets':{name:hashlib.sha256((ROOT/'app/src/main/assets'/name).read_bytes()).hexdigest() for name in BEIJING}}
    for region,name in REGIONS:
        item={'id':region,'name':name,'operators':[]}
        for provider,(operator,label) in enumerate(OPERATORS):
            profile=profiles.get((region,operator),{'channels':{}})
            channels=list(profile['channels'].values())
            record={'provider':provider,'id':operator,'name':label,'channels':len(channels),'routes':sum(len(c['urls']) for c in channels),'asset':''}
            if region=='beijing':
                asset=['bj-unicom-iptv-all.m3u','bj-mobile-iptv-all.m3u','bj-telecom-iptv.m3u'][provider]
                record.update(channels=sum(line.startswith('#EXTINF:') for line in (ROOT/'app/src/main/assets'/asset).read_text().splitlines()),asset=asset)
                record['routes']=record['channels']
            elif channels:
                record['asset']='regional/'+region+'/'+operator+'.json'
                output=out/region/(operator+'.json'); output.parent.mkdir(parents=True,exist_ok=True)
                output.write_text(json.dumps({'channels':channels},ensure_ascii=False,separators=(',',':'))+'\n')
            item['operators'].append(record)
        manifest['regions'].append(item)
    out.mkdir(parents=True,exist_ok=True)
    (out/'catalog.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
    return manifest


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--china-dir',type=Path,required=True);parser.add_argument('--dazui-dir',type=Path,required=True)
    parser.add_argument('--check',action='store_true');args=parser.parse_args()
    destination=ROOT/'app/src/main/assets/regional'
    if args.check:
        with tempfile.TemporaryDirectory(prefix='kankan-catalog-') as folder:
            temporary=Path(folder);manifest=generate(args.china_dir,args.dazui_dir,temporary)
            expected={p.relative_to(temporary):p.read_bytes() for p in temporary.rglob('*.json')}
            actual={p.relative_to(destination):p.read_bytes() for p in destination.rglob('*.json')}
            if expected!=actual: raise SystemExit('Regional catalog differs from the pinned inputs')
    else: manifest=generate(args.china_dir,args.dazui_dir,destination)
    profiles=[x for r in manifest['regions'] for x in r['operators'] if x['channels']]
    print(json.dumps({'regions':len(manifest['regions']),'profiles':len(profiles),'channels':sum(p['channels'] for p in profiles),'routes':sum(p['routes'] for p in profiles),'excluded':manifest['excluded']},ensure_ascii=False))


if __name__=='__main__': main()

#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import unittest
from urllib.parse import urlunsplit
import sys
sys.dont_write_bytecode = True

spec=importlib.util.spec_from_file_location('sources',Path(__file__).with_name('prepare-regional-sources.py'))
sources=importlib.util.module_from_spec(spec);spec.loader.exec_module(sources)

class SourceConversionTest(unittest.TestCase):
    def test_auth_is_rejected_without_removing_the_query(self):
        self.assertIsNone(sources.safe_url('http://example.test/live.m3u8?token=example')[0])
        self.assertIsNone(sources.safe_url(urlunsplit(('rtsp', 'viewer:example@example.org', '/live', '', '')))[0])
    def test_proxy_wrapper_is_restored_without_using_a_third_party_proxy(self):
        self.assertEqual(('rtp://239.1.2.3:8000',None),sources.safe_url('http://192.168.100.1:4022/rtp/239.1.2.3:8000'))
        self.assertEqual(('udp://239.1.2.3:8000',None),sources.safe_url('udp://@239.1.2.3:8000'))
    def test_invalid_group_ports_and_placeholders_are_excluded(self):
        for url in ['rtp://239.1.2.3:80000','rtp://192.168.1.1:8000','http://本地IP:4022/rtp/239.1.2.3:8000']:
            self.assertIsNone(sources.safe_url(url)[0])
    def test_channel_identity_keeps_different_programs_and_formats_apart(self):
        self.assertEqual(sources.channel_key('CCTV-1综合[高清]'),sources.channel_key('CCTV1'))
        self.assertNotEqual(sources.channel_key('CCTV5'),sources.channel_key('CCTV5+'))
        self.assertNotEqual(sources.channel_key('CCTV4'),sources.channel_key('CCTV4欧洲'))
        self.assertNotEqual(sources.channel_key('北京卫视'),sources.channel_key('北京卫视4K'))
        self.assertNotEqual(sources.channel_key('北京卫视4K'),sources.channel_key('北京卫视4K HDR'))
    def test_file_attribution_wins_over_the_incorrect_yunnan_readme_label(self):
        self.assertEqual(('yunnan','telecom'),sources.identify_file('m3u/云南电信组播.m3u'))

if __name__=='__main__':unittest.main()

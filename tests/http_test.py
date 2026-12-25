"""Compile from source and exercise HTTP behavior with synthetic accounts only."""
import http.cookiejar
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
import unittest
import urllib.error
import urllib.parse
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[1]

class SocialSphereChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.build = tempfile.TemporaryDirectory()
        subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', cls.build.name,
                        *map(str, sorted((ROOT / 'src').glob('*.java')))], check=True)
        cls.log = tempfile.TemporaryFile(mode='w+')
        env = dict(os.environ, HOST='127.0.0.1', PORT='0')
        cls.server = subprocess.Popen(['java', '-cp', cls.build.name, 'SocialSphere'], env=env, stdout=cls.log, stderr=cls.log, text=True)
        for _ in range(200):
            cls.log.seek(0)
            match = re.search(r'http://127\.0\.0\.1:(\d+)', cls.log.read())
            if match:
                cls.url = match.group(0)
                return
            if cls.server.poll() is not None: break
            time.sleep(.05)
        cls.server.terminate()
        cls.server.wait(timeout=5)
        cls.log.close()
        cls.build.cleanup()
        raise RuntimeError('Server failed to start')

    @classmethod
    def tearDownClass(cls):
        cls.server.terminate()
        cls.server.wait(timeout=5)
        cls.log.close()
        cls.build.cleanup()

    def setUp(self):
        self.cookies = http.cookiejar.CookieJar()
        self.client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.cookies))

    def request(self, path, data=None):
        if isinstance(data, dict): data = urllib.parse.urlencode(data).encode()
        try:
            response = self.client.open(self.url + path, data=data, timeout=10)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            return response.code, response.geturl(), response.read().decode()

    def register(self):
        self.email = uuid.uuid4().hex + '@example.test'
        status, url, body = self.request('/register', {'name': 'Test Person', 'email': self.email, 'password': 'synthetic-test-password', 'interests': 'java'})
        self.assertEqual(status, 200)
        self.assertTrue(url.endswith('/profile'))
        return body

    def test_unauthenticated_feed_redirects_to_login(self):
        self.assertTrue(self.request('/feed')[1].endswith('/login'))

    def test_registration_and_logout(self):
        self.register()
        self.assertTrue(any(c.name == 'SOCIAL_SESSION' for c in self.cookies))
        self.assertTrue(self.request('/logout', {})[1].endswith('/login'))
        self.assertTrue(self.request('/feed')[1].endswith('/login'))

    def test_login_after_registration(self):
        self.register()
        self.request('/logout', {})
        self.assertTrue(self.request('/login', {'email': self.email, 'password': 'synthetic-test-password'})[1].endswith('/feed'))

    def test_wrong_password_does_not_authenticate(self):
        self.register()
        self.request('/logout', {})
        self.assertIn('Invalid email or password', self.request('/login', {'email': self.email, 'password': 'incorrect'})[2])
        self.assertTrue(self.request('/feed')[1].endswith('/login'))

    def test_create_edit_delete_post_and_escape_output(self):
        self.register()
        marker = uuid.uuid4().hex
        status, _, body = self.request('/posts', {'body': '<script>' + marker + '</script>', 'mediaType': 'text'})
        self.assertEqual(status, 200)
        self.assertIn('&lt;script&gt;' + marker, body)
        self.assertNotIn('<script>' + marker, body)
        profile = self.request('/profile')[2]
        post_id = re.search(r'name="postId" value="(\d+)"', profile).group(1)
        self.assertIn('Edited ' + marker, self.request('/posts/update', {'postId': post_id, 'body': 'Edited ' + marker})[2])
        self.assertNotIn(marker, self.request('/posts/delete', {'postId': post_id})[2])

    def test_another_user_cannot_delete_post(self):
        self.register()
        marker = uuid.uuid4().hex
        self.request('/posts', {'body': marker})
        post_id = re.search(r'name="postId" value="(\d+)"', self.request('/profile')[2]).group(1)
        self.request('/logout', {})
        self.register()
        self.request('/posts/delete', {'postId': post_id})
        self.assertIn(marker, self.request('/feed')[2])

    def test_empty_profile_name_does_not_break_rendering(self):
        self.register()
        self.assertEqual(self.request('/profile', {'name': ''})[0], 400)
        self.assertEqual(self.request('/profile')[0], 200)

    def test_oversized_form_is_rejected(self):
        self.assertEqual(self.request('/login', b'email=' + b'x' * 65536)[0], 400)

    def test_malformed_url_encoding_returns_bad_request(self):
        self.assertEqual(self.request('/login', b'email=%ZZ')[0], 400)

    def test_authenticated_pages_render(self):
        self.register()
        for path in ['/feed', '/profile', '/people', '/groups', '/nearby', '/security']:
            with self.subTest(path=path): self.assertEqual(self.request(path)[0], 200)
        self.assertEqual(self.request('/does-not-exist')[0], 404)

    def test_group_creation(self):
        self.register()
        name = 'Group ' + uuid.uuid4().hex
        self.assertIn(name, self.request('/groups', {'name': name, 'description': 'Synthetic test group'})[2])

if __name__ == '__main__':
    unittest.main(verbosity=2)

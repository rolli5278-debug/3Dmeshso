"""Gradle'dagi applicationId/versiya/SDK qiymatlarini manifestga qo'shadi (oflayn yig'ish uchun)."""
import sys

src, dst = sys.argv[1], sys.argv[2]
s = open(src, encoding='utf-8').read()
s = s.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
              '<manifest xmlns:android="http://schemas.android.com/apk/res/android"\n'
              '    package="uz.model3d.market" android:versionCode="1" android:versionName="1.0">\n'
              '    <uses-sdk android:minSdkVersion="24" android:targetSdkVersion="30" />', 1)
open(dst, 'w', encoding='utf-8').write(s)

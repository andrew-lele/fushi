import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:fushi/src/media/manga/mihon/desktop_mihon_runtime.dart';
import 'package:fushi/src/media/manga/mihon/mihon_models.dart';
import 'package:http/http.dart' as http;

void main() {
  MihonRuntimeException decode(int status, Object? body) =>
      DesktopMihonRuntime.decodeErrorResponse(
        http.Response(jsonEncode(body), status),
      );

  test('source HTTP failures retain source status and diagnostic stack', () {
    for (final int status in <int>[403, 429, 500, 502, 503, 599]) {
      final MihonRuntimeException error = decode(status, <String, Object>{
        'errorKind': 'sourceHttp',
        'sourceStatusCode': status,
        'error': 'HTTP error $status',
        'errorType': 'eu.kanade.tachiyomi.network.HttpException',
        'stackTrace': 'source fixture stack',
      });
      expect(error.code, 'SOURCE_HTTP_$status');
      expect(error.message, 'Manga source returned HTTP $status');
      expect(error.details, contains('source fixture stack'));
    }
  });

  test(
    'older typed sidecar envelopes recover source 502 from transport 500',
    () {
      final MihonRuntimeException error = decode(500, <String, Object>{
        'errorType': 'eu.kanade.tachiyomi.network.HttpException',
        'code': 502,
        'error': 'HTTP error 502',
      });
      expect(error.code, 'SOURCE_HTTP_502');
    },
  );

  test(
    'internal failure text and untyped code cannot impersonate a source',
    () {
      for (final Map<String, Object> envelope in <Map<String, Object>>[
        <String, Object>{'error': 'HTTP error 502', 'code': 502},
        <String, Object>{
          'errorKind': 'bridge',
          'sourceStatusCode': 502,
          'errorType': 'eu.kanade.tachiyomi.network.HttpException',
          'code': 502,
        },
        <String, Object>{'errorKind': 'sourceHttp', 'sourceStatusCode': '502'},
        <String, Object>{'errorKind': 'sourceHttp', 'sourceStatusCode': 200},
        <String, Object>{'errorKind': 'sourceHttp', 'sourceStatusCode': 600},
      ]) {
        expect(decode(500, envelope).code, 'BRIDGE_HTTP_500');
      }
    },
  );

  test(
    'non-JSON gateway response retains transport error instead of IO error',
    () {
      for (final String body in <String>[
        '',
        '<html>Bad Gateway</html>',
        'null',
      ]) {
        final MihonRuntimeException error =
            DesktopMihonRuntime.decodeErrorResponse(http.Response(body, 502));
        expect(error.code, 'BRIDGE_HTTP_502');
        expect(error.message, 'Mihon bridge request failed');
      }
    },
  );

  // BUG-6055：桌面 sidecar 的 AndroidCompat 缺扩展链接的成员时，以前一律落成
  // BRIDGE_HTTP_500 + 「源站返回错误」，签名只躺在 sidecar.log 里。这条钉住「签名必须
  // 出现在用户能看到的文案里」，以及它不能被误当成源站/传输失败。
  test('a shim gap names the missing member instead of HTTP 500', () {
    const String missing =
        "'void android.graphics.Rect.set(int, int, int, int)'";
    final MihonRuntimeException error = decode(500, <String, Object>{
      'errorKind': 'shimMissing',
      'missingMember': missing,
      'errorType': 'java.lang.NoSuchMethodError',
      'error': 'missing method',
      'stackTrace': 'shim fixture stack',
    });
    expect(error.code, kMihonShimMissingCode);
    // message 只装签名：给人看的那一句由 online_source_error_text 本地化拼，
    // 这里保证签名完整地活着（不被折行、不被前缀吃掉）。
    expect(error.message, missing);
    expect(error.toString(), isNot(contains('HTTP 500')));
    expect(error.details, contains('shim fixture stack'));
  });

  test('a shim gap without a signature still avoids looking like a source failure', () {
    final MihonRuntimeException error = decode(500, <String, Object>{
      'errorKind': 'shimMissing',
      'errorType': 'java.lang.LinkageError',
    });
    expect(error.code, kMihonShimMissingCode);
    expect(error.message, isEmpty);
  });
}

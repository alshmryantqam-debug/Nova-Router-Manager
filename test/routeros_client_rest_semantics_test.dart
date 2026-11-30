import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:nova_router_manager/core/network/routeros_client.dart';

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test('REST print filters and CRUD methods follow RouterOS semantics', () async {
    await HttpOverrides.runZoned(() async {
    final requests = <({
      String method,
      String path,
      Map<String, String> query,
      String body,
    })>[];

    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final serverSubscription = server.listen((request) {
      unawaited(() async {
        final body = await utf8.decoder.bind(request).join();
        requests.add((
          method: request.method,
          path: request.uri.path,
          query: request.uri.queryParameters,
          body: body,
        ));

        request.response.headers.contentType = ContentType.json;
        if (request.uri.path == '/rest/system/identity') {
          request.response.write(jsonEncode(<String, String>{'name': 'test-router'}));
        } else if (request.method == 'GET' &&
            request.uri.path == '/rest/ip/address') {
          request.response.write(jsonEncode(<Map<String, String>>[
            <String, String>{'address': '10.0.0.1/24', 'disabled': 'false'},
          ]));
        } else if (request.method == 'PUT' &&
            request.uri.path == '/rest/ip/address') {
          request.response.write(jsonEncode(<String, String>{'.id': '*2'}));
        } else if (request.method == 'PATCH' &&
            request.uri.path == '/rest/ip/address/*1') {
          request.response.write(jsonEncode(<String, String>{'.id': '*1'}));
        } else if (request.method == 'DELETE' &&
            request.uri.path == '/rest/ip/address/*1') {
          request.response.statusCode = HttpStatus.noContent;
        } else {
          request.response.statusCode = HttpStatus.notFound;
          request.response.write(jsonEncode(<String, Object>{'error': 404}));
        }
        await request.response.close();
      }());
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'admin',
      password: 'test',
      useRestApi: true,
      autoReconnect: false,
      connectionTimeout: const Duration(seconds: 2),
      requestTimeout: const Duration(seconds: 2),
    );

    try {
      await client.connect();

      final rows = await client.command(
        '/ip/address/print',
        args: const <String, String>{
          '.proplist': 'address,disabled',
          'network': '10.0.0.0',
        },
      );
      expect(rows, <Map<String, String>>[
        <String, String>{'address': '10.0.0.1/24', 'disabled': 'false'},
      ]);

      await client.command(
        '/ip/address/add',
        args: const <String, String>{
          'address': '10.0.0.2/24',
          'interface': 'ether1',
        },
      );
      await client.command(
        '/ip/address/set',
        args: const <String, String>{
          'numbers': '*1',
          'comment': 'managed-by-nova',
        },
      );
      await client.command(
        '/ip/address/remove',
        args: const <String, String>{'numbers': '*1'},
      );
    } finally {
      await client.close();
      await serverSubscription.cancel();
      await server.close(force: true);
    }

    final calls = requests.skip(1).toList(growable: false);
    expect(calls, hasLength(4));

    expect(calls[0].method, 'GET');
    expect(calls[0].path, '/rest/ip/address');
    expect(calls[0].query, <String, String>{
      '.proplist': 'address,disabled',
      'network': '10.0.0.0',
    });
    expect(calls[0].body, isEmpty);

    expect(calls[1].method, 'PUT');
    expect(calls[1].path, '/rest/ip/address');
    expect(jsonDecode(calls[1].body), <String, String>{
      'address': '10.0.0.2/24',
      'interface': 'ether1',
    });

    expect(calls[2].method, 'PATCH');
    expect(calls[2].path, '/rest/ip/address/*1');
    expect(jsonDecode(calls[2].body), <String, String>{
      'comment': 'managed-by-nova',
    });

    expect(calls[3].method, 'DELETE');
    expect(calls[3].path, '/rest/ip/address/*1');
    expect(calls[3].body, isEmpty);
    }, createHttpClient: (context) => HttpClient(context: context));
  });
}

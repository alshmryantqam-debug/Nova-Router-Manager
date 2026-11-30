import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:nova_router_manager/core/network/routeros_client.dart';

void main() {
  test('closing during REST connection prevents a late reconnect', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    var requestCount = 0;
    server.listen((request) async {
      requestCount++;
      request.response.headers.contentType = ContentType.json;
      request.response.write('{"name":"unexpected"}');
      await request.response.close();
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      final connecting = client.connect();
      final connectionFailure = expectLater(connecting, throwsA(isA<StateError>()));
      await client.close();
      await connectionFailure;
      expect(client.isConnected, isFalse);
      expect(client.isAuthenticated, isFalse);
      expect(requestCount, 0);
    } finally {
      await client.close();
      await server.close(force: true);
    }
  });

  test('REST add uses PUT on the collection and sends a JSON body', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final mutation = Completer<Map<String, String>>();

    server.listen((request) async {
      request.response.headers.contentType = ContentType.json;
      if (request.uri.path == '/rest/system/identity') {
        request.response.write('{"name":"nova-test"}');
        await request.response.close();
        return;
      }

      final body = await utf8.decoder.bind(request).join();
      if (!mutation.isCompleted) {
        mutation.complete(<String, String>{
          'method': request.method,
          'path': request.uri.path,
          'contentType': request.headers.contentType?.mimeType ?? '',
          'authorization': request.headers.value(HttpHeaders.authorizationHeader) ?? '',
          'body': body,
        });
      }
      request.response.write('{"ret":"*1"}');
      await request.response.close();
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      await client.connect();
      final result = await client.command(
        '/ip/address/add',
        args: const <String, String>{
          'address': '10.20.30.1/24',
          'interface': 'ether1',
          'comment': 'NOVA:TEST:rest-payload',
        },
      );
      final received = await mutation.future.timeout(const Duration(seconds: 3));

      expect(result.single['ret'], '*1');
      expect(received['method'], 'PUT');
      expect(received['path'], '/rest/ip/address');
      expect(received['contentType'], 'application/json');
      expect(received['authorization'], 'Basic ${base64Encode(utf8.encode('nova-test:test-password'))}');
      expect(jsonDecode(received['body']!), <String, String>{
        'address': '10.20.30.1/24',
        'interface': 'ether1',
        'comment': 'NOVA:TEST:rest-payload',
      });
    } finally {
      await client.close();
      await server.close(force: true);
    }
  });

  test('REST GET filters and proplist are sent as query parameters', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final readRequest = Completer<Uri>();

    server.listen((request) async {
      request.response.headers.contentType = ContentType.json;
      if (request.uri.path == '/rest/system/identity') {
        request.response.write('{"name":"nova-test"}');
      } else {
        if (!readRequest.isCompleted) readRequest.complete(request.uri);
        request.response.write('[{"name":"ether1","running":"true"}]');
      }
      await request.response.close();
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      await client.connect();
      final rows = await client.command(
        '/interface/print',
        args: const <String, String>{
          'name': 'ether1',
          '.proplist': 'name,running',
        },
      );
      final uri = await readRequest.future.timeout(const Duration(seconds: 3));

      expect(rows.single['name'], 'ether1');
      expect(uri.path, '/rest/interface');
      expect(uri.queryParameters['name'], 'ether1');
      expect(uri.queryParameters['.proplist'], 'name,running');
    } finally {
      await client.close();
      await server.close(force: true);
    }
  });

  test('REST set and remove use item paths and the correct HTTP methods', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final requests = <Map<String, String>>[];
    final allRequests = Completer<void>();

    server.listen((request) async {
      request.response.headers.contentType = ContentType.json;
      if (request.uri.path == '/rest/system/identity') {
        request.response.write('{"name":"nova-test"}');
        await request.response.close();
        return;
      }

      final body = await utf8.decoder.bind(request).join();
      requests.add(<String, String>{
        'method': request.method,
        'path': request.uri.path,
        'body': body,
      });
      if (requests.length == 2 && !allRequests.isCompleted) allRequests.complete();
      request.response.write('{}');
      await request.response.close();
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      await client.connect();
      await client.command(
        '/ip/address/set',
        args: const <String, String>{
          'numbers': 'address-1',
          'comment': 'updated-by-nova',
        },
      );
      await client.command(
        '/ip/address/remove',
        args: const <String, String>{'numbers': 'address-1'},
      );
      await allRequests.future.timeout(const Duration(seconds: 3));

      expect(requests[0]['method'], 'PATCH');
      expect(requests[0]['path'], '/rest/ip/address/address-1');
      expect(jsonDecode(requests[0]['body']!), <String, String>{
        'comment': 'updated-by-nova',
      });
      expect(requests[1]['method'], 'DELETE');
      expect(requests[1]['path'], '/rest/ip/address/address-1');
      expect(requests[1]['body'], isEmpty);
    } finally {
      await client.close();
      await server.close(force: true);
    }
  });

  test('REST monitorStream polls once and emits interface counters', () async {
    final server = await HttpServer.bind(InternetAddress.loopbackIPv4, 0);
    final monitorRequest = Completer<Map<String, String>>();

    server.listen((request) async {
      request.response.headers.contentType = ContentType.json;
      if (request.uri.path == '/rest/system/identity') {
        request.response.write('{"name":"nova-test"}');
      } else if (request.uri.path == '/rest/interface/monitor-traffic' &&
          request.method == 'POST') {
        final body = await utf8.decoder.bind(request).join();
        if (!monitorRequest.isCompleted) {
          monitorRequest.complete(<String, String>{
            'method': request.method,
            'body': body,
          });
        }
        request.response.write(jsonEncode(<Map<String, String>>[
          <String, String>{
            'name': 'ether1',
            'rx-bits-per-second': '1250000',
            'tx-bits-per-second': '640000',
          },
        ]));
      } else {
        request.response.statusCode = HttpStatus.notFound;
        request.response.write('{}');
      }
      await request.response.close();
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      await client.connect();
      final row = await client
          .monitorStream(
            '/interface/monitor-traffic',
            args: const <String, String>{'interface': 'ether1'},
            restPollInterval: const Duration(milliseconds: 10),
          )
          .first
          .timeout(const Duration(seconds: 3));
      final received = await monitorRequest.future.timeout(const Duration(seconds: 3));

      expect(row['name'], 'ether1');
      expect(row['rx-bits-per-second'], '1250000');
      expect(row['tx-bits-per-second'], '640000');
      expect(received['method'], 'POST');
      expect(jsonDecode(received['body']!), <String, String>{
        'interface': 'ether1',
        'once': '',
      });
    } finally {
      await client.close();
      await server.close(force: true);
    }
  });

  test('closing REST client releases its persistent HTTP connection', () async {
    final server = await ServerSocket.bind(InternetAddress.loopbackIPv4, 0);
    final requestReceived = Completer<void>();
    final peerClosed = Completer<void>();
    Socket? peer;

    server.listen((socket) {
      peer = socket;
      var responded = false;
      socket.listen(
        (data) async {
          if (responded) return;
          responded = true;
          if (!requestReceived.isCompleted) requestReceived.complete();
          const body = '{"name":"nova-test"}';
          socket.write(
            'HTTP/1.1 200 OK\r\n'
            'Content-Type: application/json\r\n'
            'Content-Length: ${body.length}\r\n'
            'Connection: keep-alive\r\n'
            '\r\n'
            '$body',
          );
          await socket.flush();
        },
        onDone: () {
          if (!peerClosed.isCompleted) peerClosed.complete();
        },
        onError: (Object _) {
          if (!peerClosed.isCompleted) peerClosed.complete();
        },
      );
    });

    final client = RouterOsClient(
      host: '127.0.0.1',
      port: server.port,
      username: 'nova-test',
      password: 'test-password',
      useRestApi: true,
      autoReconnect: false,
    );

    try {
      await client.connect().timeout(const Duration(seconds: 3));
      await requestReceived.future.timeout(const Duration(seconds: 3));
      await client.close();
      await peerClosed.future.timeout(const Duration(seconds: 3));
    } finally {
      await client.close();
      peer?.destroy();
      await server.close();
    }
  });
}

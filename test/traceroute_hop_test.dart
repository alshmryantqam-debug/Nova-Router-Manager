import 'package:flutter_test/flutter_test.dart';
import 'package:nova_router_manager/features/diagnostics/traceroute_service.dart';

void main() {
  group('TracerouteHop', () {
    test('parses hop address, latency and packet loss', () {
      final hop = TracerouteHop.fromMap(
        <String, String>{
          'hop': '3',
          'address': '203.0.113.1',
          'sent': '3',
          'avg': '18ms',
          'last': '20ms',
          'best': '15ms',
          'worst': '22ms',
          'loss': '33.3%',
        },
        1,
      );

      expect(hop.number, 3);
      expect(hop.address, '203.0.113.1');
      expect(hop.latencyLabel, '18ms');
      expect(hop.lossPercent, closeTo(33.3, 0.01));
      expect(hop.qualityLabel, 'فقد جزئي');
    });

    test('preserves a RouterOS status when a hop is rejected', () {
      final hop = TracerouteHop.fromMap(
        <String, String>{
          'address': '',
          'loss': '100%',
          'status': 'network unreachable from 192.0.2.1',
        },
        4,
      );

      expect(hop.number, 4);
      expect(hop.answered, isFalse);
      expect(hop.qualityLabel, 'network unreachable from 192.0.2.1');
    });

    test('uses the fallback hop number and marks a silent hop', () {
      final hop = TracerouteHop.fromMap(
        const <String, String>{'address': '', 'loss': '100%'},
        7,
      );

      expect(hop.number, 7);
      expect(hop.qualityLabel, 'لا يوجد رد');
      expect(hop.toReportLine(), contains('* * *'));
    });

    test('clamps loss values and ignores invalid percentages', () {
      final hop = TracerouteHop.fromMap(
        const <String, String>{'loss': '150%'},
        1,
      );
      expect(hop.lossPercent, 100);

      final invalid = TracerouteHop.fromMap(
        const <String, String>{'loss': 'unknown'},
        2,
      );
      expect(invalid.lossPercent, isNull);
    });
  });
}

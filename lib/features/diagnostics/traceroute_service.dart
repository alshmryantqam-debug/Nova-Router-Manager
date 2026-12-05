import '../../core/network/routeros_client.dart';

class TracerouteHop {
  const TracerouteHop({
    required this.number,
    required this.address,
    required this.lossPercent,
    required this.sent,
    required this.last,
    required this.average,
    required this.best,
    required this.worst,
    required this.status,
  });

  final int number;
  final String address;
  final double? lossPercent;
  final String sent;
  final String last;
  final String average;
  final String best;
  final String worst;
  final String status;

  bool get answered => address.trim().isNotEmpty;

  String get qualityLabel {
    if (status.trim().isNotEmpty) return status.trim();
    if (!answered) return 'لا يوجد رد';
    final loss = lossPercent ?? 0;
    if (loss >= 50) return 'فقد مرتفع';
    if (loss > 0) return 'فقد جزئي';
    return 'مستقر';
  }

  String get latencyLabel => average.isNotEmpty
      ? average
      : last.isNotEmpty
          ? last
          : best.isNotEmpty
              ? best
              : '—';

  String toReportLine() {
    final destination = answered ? address : '* * *';
    final loss = lossPercent == null
        ? '—'
        : lossPercent!.toStringAsFixed(0) + '%';
    final statusText = status.isEmpty ? '' : '  (' + status + ')';
    return number.toString() + '  ' + destination + '  ' +
        latencyLabel + '  فقد ' + loss + statusText;
  }

  factory TracerouteHop.fromMap(Map<String, String> row, int fallbackNumber) {
    String read(List<String> keys) {
      for (final key in keys) {
        final value = row[key]?.trim();
        if (value != null && value.isNotEmpty) return value;
      }
      return '';
    }

    final rawLoss = read(const <String>['loss', 'packet-loss']);
    final normalizedLoss = rawLoss.replaceAll('%', '').trim();
    final parsedLoss = double.tryParse(normalizedLoss);

    return TracerouteHop(
      number: int.tryParse(read(const <String>['hop', 'seq', 'number'])) ??
          fallbackNumber,
      address: read(const <String>['address', 'host']),
      lossPercent: parsedLoss != null && parsedLoss.isFinite
          ? parsedLoss.clamp(0, 100).toDouble()
          : null,
      sent: read(const <String>['sent']),
      last: read(const <String>['last']),
      average: read(const <String>['avg', 'average']),
      best: read(const <String>['best']),
      worst: read(const <String>['worst']),
      status: read(const <String>['status']),
    );
  }
}

class TracerouteService {
  const TracerouteService(this.client);

  final RouterOsClient client;

  Future<List<TracerouteHop>> trace({
    required String address,
    String? interfaceName,
    int count = 1,
    int maxHops = 20,
    String protocol = 'icmp',
    bool useDns = true,
  }) async {
    final target = address.trim();
    final validTarget = RegExp(
      r'^(?:[A-Za-z0-9][A-Za-z0-9.-]{0,252}|[0-9A-Fa-f:]{2,45})$',
    ).hasMatch(target);
    if (!validTarget) {
      throw ArgumentError('أدخل عنوان IP أو اسم نطاق صالحًا.');
    }
    if (count < 1 || count > 3) {
      throw ArgumentError.value(count, 'count', 'عدد الجولات يجب أن يكون من 1 إلى 3.');
    }
    if (maxHops < 5 || maxHops > 30) {
      throw ArgumentError.value(maxHops, 'maxHops', 'عدد القفزات يجب أن يكون من 5 إلى 30.');
    }
    if (protocol != 'icmp' && protocol != 'udp') {
      throw ArgumentError.value(protocol, 'protocol', 'بروتوكول التتبع غير صالح.');
    }

    final args = <String, String>{
      'address': target,
      'count': count.toString(),
      'max-hops': maxHops.toString(),
      'timeout': '500ms',
      'protocol': protocol,
      'use-dns': useDns ? 'yes' : 'no',
    };
    final selectedInterface = interfaceName?.trim();
    if (selectedInterface != null && selectedInterface.isNotEmpty) {
      args['interface'] = selectedInterface;
    }

    // Keep the command below RouterOS REST's 60-second command window.
    final rows = await client.command(
      '/tool/traceroute',
      args: args,
      timeout: const Duration(seconds: 55),
    );

    return List<TracerouteHop>.generate(
      rows.length,
      (index) => TracerouteHop.fromMap(rows[index], index + 1),
      growable: false,
    );
  }
}

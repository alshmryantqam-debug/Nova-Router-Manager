import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers/router_providers.dart';
import 'traceroute_service.dart';

const Color _traceBg = Color(0xFF050A16);
const Color _tracePanel = Color(0xFF0B1830);
const Color _traceMuted = Color(0xFF91A6C4);
const Color _traceAccent = Color(0xFF18D9FF);
const Color _traceGreen = Color(0xFF35E5A1);
const Color _traceAmber = Color(0xFFFFB45E);
const Color _traceRed = Color(0xFFFF657A);

class TracerouteScreen extends ConsumerStatefulWidget {
  const TracerouteScreen({super.key});

  @override
  ConsumerState<TracerouteScreen> createState() => _TracerouteScreenState();
}

class _TracerouteScreenState extends ConsumerState<TracerouteScreen> {
  final TextEditingController _target = TextEditingController(text: '1.1.1.1');
  List<String> _interfaces = <String>[];
  String? _selectedInterface;
  String _protocol = 'icmp';
  int _rounds = 1;
  int _maxHops = 20;
  bool _useDns = true;
  bool _busy = false;
  String? _error;
  DateTime? _lastRun;
  List<TracerouteHop> _hops = <TracerouteHop>[];

  @override
  void initState() {
    super.initState();
    unawaited(_loadInterfaces());
  }

  @override
  void dispose() {
    _target.dispose();
    super.dispose();
  }

  Future<void> _loadInterfaces() async {
    final client = ref.read(activeRouterClientProvider);
    if (client == null) return;
    try {
      final rows = await client.command(
        '/interface/print',
        args: const <String, String>{'.proplist': 'name,running,disabled'},
      );
      final names = rows
          .where((row) =>
              (row['name'] ?? '').trim().isNotEmpty &&
              row['disabled'] != 'true')
          .map((row) => row['name']!)
          .toSet()
          .toList()
        ..sort((a, b) => a.toLowerCase().compareTo(b.toLowerCase()));
      if (!mounted) return;
      setState(() {
        _interfaces = names;
        if (_selectedInterface != null &&
            !_interfaces.contains(_selectedInterface)) {
          _selectedInterface = null;
        }
      });
    } catch (_) {
      // The automatic route remains available when interface enumeration fails.
    }
  }

  Future<void> _runTrace() async {
    if (_busy) return;
    final client = ref.read(activeRouterClientProvider);
    if (client == null) {
      setState(() => _error = 'اتصل براوتر الإدارة أولاً.');
      return;
    }

    setState(() {
      _busy = true;
      _error = null;
      _hops = <TracerouteHop>[];
    });

    try {
      final result = await TracerouteService(client).trace(
        address: _target.text,
        interfaceName: _selectedInterface,
        count: _rounds,
        maxHops: _maxHops,
        protocol: _protocol,
        useDns: _useDns,
      );
      if (!mounted) return;
      setState(() {
        _hops = result;
        _lastRun = DateTime.now();
        if (result.isEmpty) {
          _error = 'لم يُرجع الراوتر قفزات. تحقق من صلاحيات الحساب وإصدار RouterOS.';
        }
      });
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _error = error
            .toString()
            .replaceFirst('ArgumentError: ', '')
            .replaceFirst('RouterOsException: ', '');
      });
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _copyReport() async {
    if (_hops.isEmpty) return;
    final report = <String>[
      'NOVA Traceroute',
      'Target: ' + _target.text.trim(),
      'Interface: ' + (_selectedInterface ?? 'automatic'),
      'Protocol: ' + _protocol,
      'Rounds: ' + _rounds.toString() + '  Max hops: ' + _maxHops.toString(),
      '',
      ..._hops.map((hop) => hop.toReportLine()),
    ].join('\n');
    await Clipboard.setData(ClipboardData(text: report));
    if (mounted) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('تم نسخ تقرير Traceroute')),
      );
    }
  }

  Widget _panel({required String title, required Widget child}) {
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.only(bottom: 12),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: _tracePanel,
        borderRadius: BorderRadius.circular(18),
        border: Border.all(color: _traceAccent.withOpacity(.16)),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: <Widget>[
          Text(title, style: const TextStyle(
            color: Colors.white, fontSize: 13, fontWeight: FontWeight.w900,
          )),
          const SizedBox(height: 12),
          child,
        ],
      ),
    );
  }

  Widget _fieldLabel(String text) => Padding(
    padding: const EdgeInsets.only(bottom: 6),
    child: Text(text, style: const TextStyle(
      color: _traceMuted, fontSize: 11, fontWeight: FontWeight.w700,
    )),
  );

  Widget _hopCard(TracerouteHop hop) {
    final loss = hop.lossPercent ?? 0;
    final statusColor = hop.status.isNotEmpty
        ? _traceAmber
        : !hop.answered
            ? _traceRed
            : loss > 0
                ? _traceAmber
                : _traceGreen;
    final statusText = hop.status.isNotEmpty ? hop.status : hop.qualityLabel;

    return Container(
      margin: const EdgeInsets.only(bottom: 8),
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 11),
      decoration: BoxDecoration(
        color: const Color(0xFF09152A),
        borderRadius: BorderRadius.circular(15),
        border: Border.all(color: statusColor.withOpacity(.30)),
      ),
      child: Row(children: <Widget>[
        Container(
          width: 34, height: 34, alignment: Alignment.center,
          decoration: BoxDecoration(
            color: statusColor.withOpacity(.12),
            borderRadius: BorderRadius.circular(11),
            border: Border.all(color: statusColor.withOpacity(.4)),
          ),
          child: Text(hop.number.toString(), style: TextStyle(
            color: statusColor, fontSize: 14, fontWeight: FontWeight.w900,
          )),
        ),
        const SizedBox(width: 10),
        Expanded(child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: <Widget>[
            Text(
              hop.address.isEmpty ? '* * *' : hop.address,
              textDirection: TextDirection.ltr,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                color: Colors.white, fontSize: 12, fontWeight: FontWeight.w900,
              ),
            ),
            const SizedBox(height: 4),
            Text(statusText, maxLines: 2, overflow: TextOverflow.ellipsis,
              style: TextStyle(color: statusColor, fontSize: 10)),
          ],
        )),
        const SizedBox(width: 8),
        Column(crossAxisAlignment: CrossAxisAlignment.end, children: <Widget>[
          Text(hop.latencyLabel, textDirection: TextDirection.ltr,
            style: const TextStyle(
              color: _traceAccent, fontSize: 12, fontWeight: FontWeight.w900,
            )),
          const SizedBox(height: 4),
          Text(
            hop.lossPercent == null
                ? 'فقد —'
                : 'فقد ' + hop.lossPercent!.toStringAsFixed(0) + '%',
            style: const TextStyle(color: _traceMuted, fontSize: 9),
          ),
        ]),
      ]),
    );
  }

  @override
  Widget build(BuildContext context) {
    final client = ref.watch(activeRouterClientProvider);
    if (client == null) {
      return const Scaffold(
        backgroundColor: _traceBg,
        body: Center(child: Text(
          'اتصل براوتر الإدارة أولاً.',
          style: TextStyle(color: Colors.white),
        )),
      );
    }

    return Scaffold(
      backgroundColor: _traceBg,
      appBar: AppBar(
        backgroundColor: _traceBg,
        foregroundColor: Colors.white,
        title: const Text('تتبّع مسار الشبكة',
          style: TextStyle(fontSize: 17, fontWeight: FontWeight.w900)),
        actions: <Widget>[
          IconButton(
            tooltip: 'تحديث قائمة الواجهات',
            onPressed: _busy ? null : _loadInterfaces,
            icon: const Icon(Icons.refresh_rounded, color: _traceAccent),
          ),
          if (_hops.isNotEmpty)
            IconButton(
              tooltip: 'نسخ التقرير',
              onPressed: _copyReport,
              icon: const Icon(Icons.copy_rounded, color: _traceAccent),
            ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(13, 10, 13, 22),
        children: <Widget>[
          Container(
            padding: const EdgeInsets.all(14),
            margin: const EdgeInsets.only(bottom: 12),
            decoration: BoxDecoration(
              gradient: const LinearGradient(
                begin: Alignment.topRight,
                end: Alignment.bottomLeft,
                colors: <Color>[Color(0xFF0B3470), Color(0xFF08152E), Color(0xFF070D1A)],
              ),
              borderRadius: BorderRadius.circular(19),
              border: Border.all(color: _traceAccent.withOpacity(.38)),
            ),
            child: Row(children: <Widget>[
              Container(
                width: 48, height: 48,
                decoration: BoxDecoration(
                  color: _traceAccent.withOpacity(.13),
                  borderRadius: BorderRadius.circular(15),
                ),
                child: const Icon(Icons.route_rounded, color: _traceAccent, size: 27),
              ),
              const SizedBox(width: 11),
              const Expanded(child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Text('اكتشف أين يتوقف المسار', style: TextStyle(
                    color: Colors.white, fontWeight: FontWeight.w900, fontSize: 13,
                  )),
                  SizedBox(height: 4),
                  Text(
                    'الفحص ينفّذ من الراوتر نفسه، ويمكن تحديد WAN للخروج.',
                    style: TextStyle(color: _traceMuted, fontSize: 10, height: 1.4),
                  ),
                ],
              )),
            ]),
          ),
          _panel(
            title: 'وجهة التتبّع',
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: <Widget>[
                TextField(
                  controller: _target,
                  enabled: !_busy,
                  autocorrect: false,
                  keyboardType: TextInputType.url,
                  textDirection: TextDirection.ltr,
                  style: const TextStyle(
                    color: Colors.white, fontSize: 15, fontWeight: FontWeight.w800,
                  ),
                  decoration: const InputDecoration(
                    hintText: '1.1.1.1 أو example.com',
                    prefixIcon: Icon(Icons.public_rounded, color: _traceAccent),
                  ),
                  onSubmitted: (_) => _runTrace(),
                ),
                const SizedBox(height: 10),
                Wrap(
                  spacing: 7,
                  runSpacing: 7,
                  children: <String>['1.1.1.1', '8.8.8.8', 'google.com'].map(
                    (value) => ActionChip(
                      label: Text(value, textDirection: TextDirection.ltr),
                      onPressed: _busy ? null : () => setState(() => _target.text = value),
                      backgroundColor: const Color(0xFF0D2444),
                      side: BorderSide(color: _traceAccent.withOpacity(.24)),
                      labelStyle: const TextStyle(color: Colors.white, fontSize: 10),
                    ),
                  ).toList(),
                ),
                const SizedBox(height: 13),
                _fieldLabel('واجهة الخروج (مفيد لفحص كل خط WAN)'),
                DropdownButtonFormField<String>(
                  initialValue: _selectedInterface ?? '',
                  isExpanded: true,
                  dropdownColor: _tracePanel,
                  style: const TextStyle(color: Colors.white, fontSize: 12),
                  decoration: const InputDecoration(
                    prefixIcon: Icon(Icons.lan_rounded, color: _traceAccent),
                  ),
                  items: <DropdownMenuItem<String>>[
                    const DropdownMenuItem<String>(
                      value: '', child: Text('تلقائي حسب جدول التوجيه'),
                    ),
                    ..._interfaces.map((name) => DropdownMenuItem<String>(
                      value: name, child: Text(name, textDirection: TextDirection.ltr),
                    )),
                  ],
                  onChanged: _busy ? null : (value) => setState(
                    () => _selectedInterface =
                        value == null || value.isEmpty ? null : value,
                  ),
                ),
                const SizedBox(height: 12),
                Row(children: <Widget>[
                  Expanded(child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      _fieldLabel('البروتوكول'),
                      DropdownButtonFormField<String>(
                        initialValue: _protocol,
                        isExpanded: true,
                        dropdownColor: _tracePanel,
                        style: const TextStyle(color: Colors.white, fontSize: 12),
                        items: const <DropdownMenuItem<String>>[
                          DropdownMenuItem(value: 'icmp', child: Text('ICMP')),
                          DropdownMenuItem(value: 'udp', child: Text('UDP')),
                        ],
                        onChanged: _busy ? null : (value) => setState(
                          () => _protocol = value ?? _protocol,
                        ),
                      ),
                    ],
                  )),
                  const SizedBox(width: 9),
                  Expanded(child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: <Widget>[
                      _fieldLabel('عدد الجولات'),
                      DropdownButtonFormField<int>(
                        initialValue: _rounds,
                        isExpanded: true,
                        dropdownColor: _tracePanel,
                        style: const TextStyle(color: Colors.white, fontSize: 12),
                        items: const <DropdownMenuItem<int>>[
                          DropdownMenuItem(value: 1, child: Text('جولة واحدة')),
                          DropdownMenuItem(value: 2, child: Text('جولتان')),
                          DropdownMenuItem(value: 3, child: Text('3 جولات')),
                        ],
                        onChanged: _busy ? null : (value) => setState(
                          () => _rounds = value ?? 1,
                        ),
                      ),
                    ],
                  )),
                ]),
                const SizedBox(height: 12),
                _fieldLabel('أقصى عدد للقفزات'),
                DropdownButtonFormField<int>(
                  initialValue: _maxHops,
                  dropdownColor: _tracePanel,
                  style: const TextStyle(color: Colors.white, fontSize: 12),
                  items: const <DropdownMenuItem<int>>[
                    DropdownMenuItem(value: 10, child: Text('10 قفزات')),
                    DropdownMenuItem(value: 20, child: Text('20 قفزة')),
                    DropdownMenuItem(value: 30, child: Text('30 قفزة')),
                  ],
                  onChanged: _busy ? null : (value) => setState(
                    () => _maxHops = value ?? 20,
                  ),
                ),
                SwitchListTile(
                  contentPadding: EdgeInsets.zero,
                  dense: true,
                  activeThumbColor: _traceGreen,
                  title: const Text('إظهار أسماء الأجهزة DNS',
                    style: TextStyle(color: Colors.white, fontSize: 11)),
                  subtitle: const Text(
                    'يستخدم DNS الخاص بالراوتر لعكس عناوين القفزات',
                    style: TextStyle(color: _traceMuted, fontSize: 9),
                  ),
                  value: _useDns,
                  onChanged: _busy ? null : (value) => setState(() => _useDns = value),
                ),
                const SizedBox(height: 7),
                SizedBox(
                  width: double.infinity,
                  height: 50,
                  child: FilledButton.icon(
                    onPressed: _busy ? null : _runTrace,
                    icon: _busy
                        ? const SizedBox(
                            width: 18, height: 18,
                            child: CircularProgressIndicator(strokeWidth: 2, color: Colors.white),
                          )
                        : const Icon(Icons.play_arrow_rounded),
                    label: Text(_busy ? 'جارٍ تتبّع المسار...' : 'ابدأ تتبّع المسار'),
                    style: FilledButton.styleFrom(
                      backgroundColor: const Color(0xFF006EEB),
                      foregroundColor: Colors.white,
                      textStyle: const TextStyle(fontWeight: FontWeight.w900, fontSize: 13),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
                    ),
                  ),
                ),
              ],
            ),
          ),
          if (_error != null)
            Container(
              margin: const EdgeInsets.only(bottom: 12),
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: _traceRed.withOpacity(.08),
                borderRadius: BorderRadius.circular(13),
                border: Border.all(color: _traceRed.withOpacity(.35)),
              ),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  const Icon(Icons.error_outline_rounded, color: _traceRed, size: 18),
                  const SizedBox(width: 8),
                  Expanded(child: Text(_error!,
                    style: const TextStyle(color: _traceRed, fontSize: 11, height: 1.45))),
                ],
              ),
            ),
          if (_hops.isNotEmpty)
            _panel(
              title: 'نتيجة المسار · ' + _hops.length.toString() + ' قفزات',
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: <Widget>[
                  Row(children: <Widget>[
                    const Icon(Icons.check_circle_rounded, color: _traceGreen, size: 16),
                    const SizedBox(width: 6),
                    Expanded(child: Text(
                      'آخر فحص: ' + (_lastRun == null ? 'الآن' : TimeOfDay.fromDateTime(_lastRun!).format(context)),
                      style: const TextStyle(color: _traceMuted, fontSize: 10),
                    )),
                    TextButton.icon(
                      onPressed: _copyReport,
                      icon: const Icon(Icons.copy_rounded, size: 15),
                      label: const Text('نسخ التقرير'),
                    ),
                  ]),
                  const SizedBox(height: 4),
                  ..._hops.map(_hopCard),
                ],
              ),
            ),
          const Padding(
            padding: EdgeInsets.fromLTRB(4, 0, 4, 12),
            child: Text(
              'عدم رد بعض القفزات لا يعني دائماً انقطاع الإنترنت؛ قد تمنع أجهزة المسار رسائل ICMP. النتائج تُقرأ من الراوتر المحدد ولا تغيّر إعداداته.',
              style: TextStyle(color: _traceMuted, fontSize: 10, height: 1.5),
            ),
          ),
        ],
      ),
    );
  }
}

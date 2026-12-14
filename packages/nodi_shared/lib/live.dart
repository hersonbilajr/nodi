import 'dart:async';
import 'dart:io';
import 'dart:math';
import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'nodi_shared.dart' show NodiApi;

const apiBase = String.fromEnvironment('API_BASE',
    defaultValue: 'http://127.0.0.1:8080/api/v1');

String newNonce() {
  final random = Random.secure();
  final bytes = List<int>.generate(16, (_) => random.nextInt(256));
  bytes[6] = (bytes[6] & 15) | 64;
  bytes[8] = (bytes[8] & 63) | 128;
  final value = bytes.map((x) => x.toRadixString(16).padLeft(2, '0')).join();
  return '${value.substring(0, 8)}-${value.substring(8, 12)}-${value.substring(12, 16)}-${value.substring(16, 20)}-${value.substring(20)}';
}

typedef Payload = Map<String, dynamic>;

/// One authenticated channel and retry queue per signed-in session.
class LiveClient extends ChangeNotifier {
  LiveClient(this.api, this.token);
  final NodiApi api;
  final String? Function() token;
  final _pending = <({String trip, Payload data})>[];
  final Map<String, String> warnings = {};
  WebSocket? _socket;
  Timer? _retry, _renew, _drain;
  bool _closed = false, _sending = false, connected = false;
  int _backoff = 1;
  String? changed;
  bool pending(String id) => _pending.any((e) => e.trip == id);

  void _signal(String? trip) {
    if (_closed) return;
    changed = trip;
    notifyListeners();
  }

  Future<void> connect() async {
    if (_closed) return;
    try {
      final base = Uri.parse(apiBase);
      final ws = await WebSocket.connect(
              base
                  .replace(
                      scheme: base.scheme == 'https' ? 'wss' : 'ws',
                      path: '/ws')
                  .toString(),
              protocols: ['v12.stomp'],
              headers: {'Authorization': 'Bearer ${token()}'})
          .timeout(const Duration(seconds: 10));
      if (_closed) {
        await ws.close();
        return;
      }
      _socket = ws;
      ws.pingInterval = const Duration(seconds: 20);
      _renew = Timer(const Duration(minutes: 12), () => ws.close());
      ws.add(
          'CONNECT\naccept-version:1.2\nhost:${base.host}\nheart-beat:0,0\n\n\u0000');
      await for (final frame in ws) {
        if (_closed) break;
        final text = frame is String ? frame : utf8.decode(frame as List<int>);
        if (text.startsWith('CONNECTED')) {
          ws.add(
              'SUBSCRIBE\nid:nodi\ndestination:/user/queue/events\nack:auto\n\n\u0000');
          connected = true;
          _backoff = 1;
          _signal(null);
          unawaited(flush());
        } else if (text.startsWith('MESSAGE')) {
          final event = jsonDecode(
              text.substring(text.indexOf('\n\n') + 2).split('\u0000').first);
          _signal(event['tripId']);
        } else if (text.startsWith('ERROR')) {
          break;
        }
      }
    } catch (_) {
      // HTTPS requests also rotate the JWT before the next handshake.
      if (!_closed) {
        try {
          await api('GET', 'me');
        } catch (_) {}
      }
    } finally {
      _renew?.cancel();
      _socket?.close();
      connected = false;
      if (!_closed) {
        _signal(null);
        _retry = Timer(Duration(seconds: _backoff), connect);
        _backoff = min(30, _backoff * 2);
      }
    }
  }

  Future<void> queue(String id, String action,
      {String? message, int? fee}) async {
    if (_closed || pending(id)) return;
    warnings.remove(id);
    _pending.add((
      trip: id,
      data: {
        'action': action,
        'nonce': newNonce(),
        if (message != null) 'message': message,
        if (fee != null) 'expectedFee': fee
      }
    ));
    _signal(id);
    await flush();
  }

  Future<void> flush() async {
    if (_sending || _closed) return;
    _sending = true;
    try {
      while (_pending.isNotEmpty && !_closed) {
        final entry = _pending.first;
        try {
          await api('POST', 'live/${entry.trip}/commands', entry.data);
          warnings.remove(entry.trip);
        } on StateError catch (e) {
          warnings[entry.trip] = e.message;
        } catch (_) {
          _drain?.cancel();
          _drain = Timer(const Duration(seconds: 4), flush);
          break;
        }
        if (_closed) return;
        _pending.removeAt(0);
        _signal(entry.trip);
      }
    } finally {
      _sending = false;
    }
  }

  @override
  void dispose() {
    _closed = true;
    _pending.clear();
    _socket?.close();
    _retry?.cancel();
    _renew?.cancel();
    _drain?.cancel();
    super.dispose();
  }
}

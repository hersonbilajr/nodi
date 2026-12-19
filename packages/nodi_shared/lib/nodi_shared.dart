import 'history.dart';
export 'history.dart';
import 'dart:convert';
import 'live.dart';
export 'live.dart';
export 'trip_panel.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

final clientProvider = Provider<http.Client>((ref) {
  final client = http.Client();
  ref.onDispose(client.close);
  return client;
});

typedef NodiApi = Future<Map<String, dynamic>>
    Function(String method, String path, [Map<String, dynamic>? data]);
typedef PlannerBuilder = Widget Function(NodiApi api, LiveClient live);

class NodiApp extends StatelessWidget {
  const NodiApp(
      {super.key, required this.title, this.planner, this.driver = false});
  final String title;
  final PlannerBuilder? planner;
  final bool driver;
  @override
  Widget build(BuildContext context) => ProviderScope(
          child: MaterialApp(
        title: title,
        theme: ThemeData(colorSchemeSeed: const Color(0xff07534e)),
        darkTheme: ThemeData(
            brightness: Brightness.dark,
            colorSchemeSeed: const Color(0xff07534e)),
        debugShowCheckedModeBanner: false,
        home: ProfileScreen(title: title, planner: planner, driver: driver),
      ));
}

class ProfileScreen extends ConsumerStatefulWidget {
  const ProfileScreen(
      {super.key, required this.title, this.planner, this.driver = false});
  final String title;
  final PlannerBuilder? planner;
  final bool driver;
  @override
  ConsumerState<ProfileScreen> createState() => _ProfileState();
}

class _ProfileState extends ConsumerState<ProfileScreen> {
  final phone = TextEditingController(text: '+258');
  final code = TextEditingController();
  final name = TextEditingController();
  String? challenge, hint, access, refresh, error;
  bool busy = false;

  LiveClient? live;
  Future<void>? refreshing;

  Future<void> rotate() async {
    final result =
        await send('POST', 'auth/token/refresh', {'refreshToken': refresh!});
    access = result['accessToken'];
    refresh = result['refreshToken'];
  }

  Future<Map<String, dynamic>> api(String method, String path,
      [Map<String, dynamic>? data]) async {
    final previous = access;
    try {
      return await send(method, path, data);
    } on _SessionExpired {
      if (access == previous) {
        refreshing ??= rotate().whenComplete(() => refreshing = null);
        await refreshing;
      }
      return send(method, path, data);
    }
  }

  Future<Map<String, dynamic>> send(
      String method, String path, Map<String, dynamic>? data) async {
    const base = String.fromEnvironment('API_BASE',
        defaultValue: 'http://127.0.0.1:8080/api/v1');
    final request = http.Request(method, Uri.parse('$base/$path'));
    request.headers['Content-Type'] = 'application/json';
    if (access != null && !path.startsWith('auth/'))
      request.headers['Authorization'] = 'Bearer $access';
    if (data != null) request.body = jsonEncode(data);
    final response = await ref
        .read(clientProvider)
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 15));
    if ((response.statusCode == 401 || response.statusCode == 403) &&
        path.startsWith('auth/otp/')) {
      throw StateError('Verificação indisponível ou código inválido.');
    }
    if (response.statusCode == 401 && !path.startsWith('auth/')) {
      throw _SessionExpired();
    }
    if (response.statusCode == 409 && path == 'quotes')
      throw StateError('Cupão inválido ou expirado.');
    if (response.statusCode == 409) {
      throw StateError('O pedido já não está disponível. Actualiza os dados.');
    }
    if (response.statusCode == 403 && path.startsWith('drivers/')) {
      throw StateError(
          'A conta precisa de aprovação como motorista. Volta a entrar após a aprovação.');
    }
    if (response.statusCode == 422 && path.contains('/location')) {
      throw StateError(
          'Confirma o relógio e a localização em Maputo ou Matola.');
    }
    if (response.statusCode == 422) {
      throw StateError(
          'Escolhe dois pontos distintos junto a uma estrada em Maputo ou Matola.');
    }
    if (response.statusCode >= 500 && path.startsWith("live/"))
      throw http.ClientException("Retry");
    if (response.statusCode >= 500) {
      throw StateError(
          'Serviço temporariamente indisponível. Tenta novamente.');
    }
    if (response.statusCode >= 400) {
      throw StateError(response.statusCode == 429
          ? 'Limite atingido. Tenta mais tarde.'
          : 'Pedido recusado (${response.statusCode}). Verifica os dados.');
    }
    return response.body.isEmpty
        ? {}
        : jsonDecode(utf8.decode(response.bodyBytes)) as Map<String, dynamic>;
  }

  Future<void> perform(Future<void> Function() action) async {
    setState(() {
      busy = true;
      error = null;
    });
    try {
      await action();
    } catch (e) {
      error =
          e is StateError ? e.message : 'A ligação falhou. Tenta novamente.';
    } finally {
      if (mounted)
        setState(() {
          busy = false;
        });
    }
  }

  Future<void> submit() async {
    if (access != null) {
      try {
        await unregisterPush(api);
      } catch (_) {/* Logout must remain available offline. */}
      await api('POST', 'auth/logout', {'refreshToken': refresh!});
      live?.dispose();
      live = null;
      access = refresh = challenge = hint = null;
      code.clear();
    } else if (challenge == null) {
      final result =
          await api('POST', 'auth/otp/request', {'phone': phone.text.trim()});
      challenge = result['challengeId'];
      hint = result['developmentCode'];
    } else {
      final result = await api('POST', 'auth/otp/verify',
          {'challengeId': challenge!, 'code': code.text.trim()});
      access = result['accessToken'];
      refresh = result['refreshToken'];
      challenge = hint = null;
      final profile = await api('GET', 'me');
      if (mounted) {
        name.text = profile['displayName'];
        if (widget.planner != null) openPlanner();
      }
    }
  }

  void openPlanner() {
    live ??= LiveClient(api, () => access)..connect();
    Navigator.of(context)
        .push(MaterialPageRoute(builder: (_) => widget.planner!(api, live!)));
  }

  Future<void> save() async {
    final profile = await api('PATCH', 'me', {'displayName': name.text.trim()});
    if (mounted) {
      name.text = profile['displayName'];
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Perfil actualizado.')));
    }
  }

  @override
  void dispose() {
    live?.dispose();
    phone.dispose();
    code.dispose();
    name.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: SafeArea(
            child: ListView(padding: const EdgeInsets.all(24), children: [
          Text(access != null ? 'O meu perfil' : 'Entrar',
              style: Theme.of(context).textTheme.headlineMedium),
          const SizedBox(height: 24),
          if (access != null) ...[
            if (widget.planner != null)
              FilledButton.icon(
                  onPressed: busy ? null : openPlanner,
                  icon: const Icon(Icons.map_outlined),
                  label: Text(
                      widget.driver ? 'Disponibilidade' : 'Planear viagem')),
            const SizedBox(height: 12),
            TextField(
                controller: name,
                maxLength: 80,
                decoration: const InputDecoration(labelText: 'Nome')),
            OutlinedButton(
                onPressed: busy ? null : () => perform(save),
                child: const Text('Guardar nome')),
          ] else if (challenge == null)
            TextField(
                controller: phone,
                keyboardType: TextInputType.phone,
                decoration:
                    const InputDecoration(labelText: 'Número de telefone'))
          else ...[
            TextField(
                controller: code,
                keyboardType: TextInputType.number,
                maxLength: 6,
                decoration:
                    const InputDecoration(labelText: 'Código de verificação')),
            if (hint != null) Text('Código local de desenvolvimento: $hint'),
            TextButton(
                onPressed: busy
                    ? null
                    : () => setState(() {
                          challenge = hint = null;
                          code.clear();
                        }),
                child: const Text('Pedir novo código')),
          ],
          if (error != null) Semantics(liveRegion: true, child: Text(error!)),
          const SizedBox(height: 16),
          FilledButton(
              onPressed: busy ? null : () => perform(submit),
              child: Text(access != null
                  ? 'Terminar sessão'
                  : challenge == null
                      ? 'Pedir código'
                      : 'Verificar código')),
        ])),
      );
}

class _SessionExpired implements Exception {}

import 'dart:convert';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:http/http.dart' as http;

final clientProvider = Provider<http.Client>((ref) {
  final client = http.Client();
  ref.onDispose(client.close);
  return client;
});

class NodiApp extends StatelessWidget {
  const NodiApp({super.key, required this.title});
  final String title;
  @override
  Widget build(BuildContext context) => ProviderScope(
          child: MaterialApp(
        title: title,
        theme: ThemeData(colorSchemeSeed: const Color(0xff07534e)),
        darkTheme: ThemeData(
            brightness: Brightness.dark,
            colorSchemeSeed: const Color(0xff07534e)),
        home: ProfileScreen(title: title),
      ));
}

class ProfileScreen extends ConsumerStatefulWidget {
  const ProfileScreen({super.key, required this.title});
  final String title;
  @override
  ConsumerState<ProfileScreen> createState() => _ProfileState();
}

class _ProfileState extends ConsumerState<ProfileScreen> {
  final phone = TextEditingController(text: '+258');
  final code = TextEditingController();
  final name = TextEditingController();
  String? challenge, hint, access, refresh, error;
  bool busy = false;

  Future<Map<String, dynamic>> api(String method, String path,
      [Map<String, String>? data]) async {
    const base = String.fromEnvironment('API_BASE',
        defaultValue: 'http://127.0.0.1:8080/api/v1');
    final request = http.Request(method, Uri.parse('$base/$path'));
    request.headers['Content-Type'] = 'application/json';
    if (access != null) request.headers['Authorization'] = 'Bearer $access';
    if (data != null) request.body = jsonEncode(data);
    final response = await ref
        .read(clientProvider)
        .send(request)
        .then(http.Response.fromStream)
        .timeout(const Duration(seconds: 15));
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
      await api('POST', 'auth/logout', {'refreshToken': refresh!});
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
      if (mounted) name.text = profile['displayName'];
    }
  }

  Future<void> save() async {
    final rotated =
        await api('POST', 'auth/token/refresh', {'refreshToken': refresh!});
    access = rotated['accessToken'];
    refresh = rotated['refreshToken'];
    final profile = await api('PATCH', 'me', {'displayName': name.text.trim()});
    if (mounted) {
      name.text = profile['displayName'];
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Perfil actualizado.')));
    }
  }

  @override
  void dispose() {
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

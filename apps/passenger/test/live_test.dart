import 'dart:io';
import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_shared/nodi_shared.dart';

void main() {
  test('Repete a mesma chave e a mesma taxa após uma falha de rede', () async {
    final sent = <Payload>[];
    final live = LiveClient((method, path, [body]) async {
      sent.add(body!);
      if (sent.length == 1) throw const SocketException('Sem rede');
      return {'status': 'CANCELLED'};
    }, () => null);
    addTearDown(live.dispose);
    await live.queue('t', 'CANCELLED', fee: 2000);
    expect(live.pending('t'), isTrue);
    await live.flush();
    expect(live.pending('t'), isFalse);
    expect(sent.last['nonce'], sent.first['nonce']);
    expect(sent.last['expectedFee'], 2000);
    expect(sent.length, 2);
  });
}

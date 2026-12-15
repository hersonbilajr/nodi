import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_shared/nodi_shared.dart';

void main() {
  testWidgets('Histórico mostra o valor e pede confirmação', (tester) async {
    var requests = 0;
    Future<Map<String, dynamic>> api(String method, String path,
        [Map<String, dynamic>? body]) async {
      if (method == 'POST') {
        requests++;
        expect(path, 'history/123/payment');
        expect(body, {'method': 'CASH'});
      }
      return {
        'simulation': true,
        'items': [
          {
            'id': '123',
            'date': '2026-12-14T10:00:00Z',
            'status': 'COMPLETED',
            'gross': 12001,
            'paid': false,
            'method': requests > 0 ? 'CASH' : null
          }
        ]
      };
    }

    await tester
        .pumpWidget(MaterialApp(home: HistoryScreen(api: api, driver: false)));
    await tester.pumpAndSettle();
    expect(find.text('120,01 MZN'), findsOneWidget);
    await tester.tap(find.text('Dinheiro'));
    await tester.pumpAndSettle();
    expect(requests, 0);
    await tester.tap(find.text('Confirmar'));
    await tester.pumpAndSettle();
    expect(requests, 1);
    expect(find.text('Dinheiro · Pendente'), findsOneWidget);
  });
}

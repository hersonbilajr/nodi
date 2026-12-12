import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:nodi_driver/dispatch.dart';

void main() {
  testWidgets('Aceitar uma oferta retira os comandos de resposta',
      (tester) async {
    bool accepted = false;
    await tester.pumpWidget(MaterialApp(
        home: DispatchScreen(
            positions: () async => const Stream.empty(),
            api: (method, path, [data]) async {
              if (method == 'POST') {
                expect(path, 'drivers/me/offers/one/accept');
                accepted = true;
                return {};
              }
              if (method == 'DELETE') return {};
              return {
                'category': 'STANDARD',
                'online': true,
                if (accepted)
                  'trip': {'etaSeconds': 70}
                else
                  'offer': {
                    'id': 'one',
                    'etaSeconds': 70,
                    'totalCents': 15000,
                    'meters': 5200,
                    'pickupLat': -25.96,
                    'pickupLon': 32.56,
                    'destinationLat': -25.97,
                    'destinationLon': 32.5,
                    'expiresAt': DateTime.now()
                        .add(const Duration(seconds: 15))
                        .toIso8601String()
                  }
              };
            })));
    await tester.pumpAndSettle();
    await tester.tap(find.byType(Switch));
    await tester.pump();
    await tester.pump(const Duration(seconds: 2));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.text('Aceitar'));
    await tester.tap(find.text('Aceitar'));
    await tester.pumpAndSettle();
    expect(find.text('Viagem aceite'), findsOneWidget);
    expect(find.text('Recusar'), findsNothing);
    await tester.pumpWidget(const SizedBox());
  });
}

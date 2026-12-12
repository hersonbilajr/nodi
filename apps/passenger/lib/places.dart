import 'dart:async';
import 'package:flutter/material.dart';
import 'package:maplibre_gl/maplibre_gl.dart';
import 'package:nodi_shared/nodi_shared.dart';

typedef Json = Map<String, dynamic>;

LatLng coordinates(Json point) =>
    LatLng((point['lat'] as num).toDouble(), (point['lon'] as num).toDouble());

class Place {
  final String label;
  final LatLng point;
  final String? id;
  const Place(this.label, this.point, [this.id]);
  factory Place.parse(Json data) =>
      Place(data['label'], coordinates(data['point']), data['id']);
  Json get position => {'lat': point.latitude, 'lon': point.longitude};
}

String explain(Object error) => error is StateError
    ? error.message
    : 'Ligação indisponível. Tenta novamente.';

class PlacePicker extends StatefulWidget {
  final NodiApi api;
  final String title;
  final VoidCallback onMap;
  const PlacePicker(
      {super.key, required this.api, required this.title, required this.onMap});

  @override
  State<PlacePicker> createState() => _PlacePickerState();
}

class _PlacePickerState extends State<PlacePicker> {
  Timer? debounce;
  int revision = 0;
  List<Place> items = [];
  String? message;
  bool loading = false;
  String query = '';

  @override
  void initState() {
    super.initState();
    load('', ++revision);
  }

  @override
  void dispose() {
    debounce?.cancel();
    super.dispose();
  }

  void search(String text) {
    debounce?.cancel();
    query = text.trim();
    final key = ++revision;
    setState(() {
      items = [];
      message = null;
      loading = true;
    });
    if (query.isNotEmpty && query.length < 3) {
      setState(() {
        message = 'Escreve pelo menos três caracteres.';
        loading = false;
      });
      return;
    }
    debounce = Timer(const Duration(milliseconds: 500), () => load(query, key));
  }

  Future<void> load(String value, int key) async {
    try {
      final result = await widget.api(
          'GET',
          value.isEmpty
              ? 'me/favorites'
              : 'places/autocomplete?q=${Uri.encodeQueryComponent(value)}');
      if (!mounted || key != revision) return;
      items =
          (result['items'] as List).map((item) => Place.parse(item)).toList();
      if (result['limited'] == true) {
        message = 'Pesquisa limitada. Podes escolher um ponto no mapa.';
      } else if (items.isEmpty) {
        message = value.isEmpty
            ? 'Os locais que guardares aparecem aqui.'
            : 'Sem resultados nesta zona.';
      }
    } catch (e) {
      if (mounted && key == revision) message = explain(e);
    } finally {
      if (mounted && key == revision)
        setState(() {
          loading = false;
        });
    }
  }

  Future<void> remove(Place item) async {
    try {
      await widget.api('DELETE', 'me/favorites/${item.id}');
      if (mounted && query.isEmpty) search('');
    } catch (e) {
      if (mounted)
        setState(() {
          message = explain(e);
        });
    }
  }

  @override
  Widget build(BuildContext context) => Scaffold(
        appBar: AppBar(title: Text(widget.title)),
        body: SafeArea(
            child: Column(children: [
          Padding(
              padding: const EdgeInsets.fromLTRB(16, 8, 16, 8),
              child: TextField(
                autofocus: true,
                onChanged: search,
                maxLength: 100,
                decoration: const InputDecoration(
                    prefixIcon: Icon(Icons.search),
                    hintText: 'Rua, bairro ou ponto de referência',
                    counterText: '',
                    border: OutlineInputBorder()),
              )),
          ListTile(
              leading: const Icon(Icons.location_pin),
              title: const Text('Escolher no mapa'),
              onTap: () {
                widget.onMap();
                Navigator.pop(context);
              }),
          if (loading) const LinearProgressIndicator(),
          Expanded(
              child: ListView(children: [
            if (query.isEmpty) const ListTile(title: Text('Favoritos')),
            if (message != null)
              Padding(padding: const EdgeInsets.all(16), child: Text(message!)),
            for (final item in items)
              ListTile(
                leading: Icon(item.id == null
                    ? Icons.place_outlined
                    : Icons.star_rounded),
                title: Text(item.label),
                subtitle: Text(
                    '${item.point.latitude.toStringAsFixed(5)}, ${item.point.longitude.toStringAsFixed(5)}'),
                trailing: item.id == null
                    ? null
                    : IconButton(
                        tooltip: 'Remover dos favoritos',
                        icon: const Icon(Icons.delete_outline),
                        onPressed: () => remove(item)),
                onTap: () => Navigator.pop(context, item),
              ),
          ])),
        ])),
      );
}

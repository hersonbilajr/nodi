import 'package:flutter/material.dart';
import 'package:nodi_shared/nodi_shared.dart';
import 'planner.dart';

void main() => runApp(NodiApp(
      title: 'NODI · Passageiro',
      planner: (api, live) => Planner(api: api, live: live),
    ));

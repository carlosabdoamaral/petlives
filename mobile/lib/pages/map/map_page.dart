import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:mobile/shared/colors.dart';

class MapPage extends StatefulWidget {
  const MapPage({super.key});

  @override
  State<MapPage> createState() => _MapPageState();
}

class _MapPageState extends State<MapPage> {
  @override
  Widget build(BuildContext context) {
    String searchText = "";

    return Scaffold(
      appBar: AppBar(
        title: Text(
          "Mapa",
          style: GoogleFonts.playfairDisplay(),
        ),
        backgroundColor: backgroundColor,
        centerTitle: false,
      ),
      backgroundColor: backgroundColor,
      body: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        child: Column(
          children: [
            Text("Map"),
          ],
        ),
      ),
    );
  }
}

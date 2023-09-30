import 'package:flutter/material.dart';
import 'package:mobile/components/daily_challenge.dart';
import 'package:mobile/components/post.dart';
import 'package:mobile/shared/colors.dart';
import 'package:google_fonts/google_fonts.dart';

class FeedPage extends StatefulWidget {
  const FeedPage({super.key});

  @override
  State<FeedPage> createState() => _FeedPageState();
}

class _FeedPageState extends State<FeedPage> {
  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: backgroundColor,
      appBar: AppBar(
        title: Text(
          "PetLives",
          style: GoogleFonts.playfairDisplay(),
        ),
        backgroundColor: backgroundColor,
        centerTitle: false,
      ),
      body: SafeArea(
        child: SingleChildScrollView(
          child: Padding(
            padding: const EdgeInsets.all(8.0),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                DailyChallengeComponent(),
                for (var i = 0; i <= 10; i++) PostComponent(),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

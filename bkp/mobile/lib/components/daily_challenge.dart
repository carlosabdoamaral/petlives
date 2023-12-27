import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'package:mobile/shared/colors.dart';

class DailyChallengeComponent extends StatefulWidget {
  const DailyChallengeComponent({super.key});

  @override
  State<DailyChallengeComponent> createState() =>
      _DailyChallengeComponentState();
}

class _DailyChallengeComponentState extends State<DailyChallengeComponent> {
  bool alreadyDone = false;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: () {
        setState(() {
          alreadyDone = !alreadyDone;
        });
      },
      child: Container(
        width: double.infinity,
        padding: const EdgeInsets.symmetric(
          horizontal: 15,
          vertical: 30,
        ),
        decoration: BoxDecoration(
          color: alreadyDone
              ? accentGreenColor.withOpacity(0.3)
              : Colors.transparent,
          border: Border.all(color: accentGreenColor, width: 1),
          borderRadius: const BorderRadius.all(
            Radius.circular(30),
          ),
        ),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.center,
          children: [
            Container(
              padding: const EdgeInsets.all(5),
              decoration: BoxDecoration(
                color: alreadyDone
                    ? accentGreenColor.withOpacity(0.3)
                    : Colors.transparent,
                border: Border.all(color: accentGreenColor, width: 1),
                borderRadius: const BorderRadius.all(
                  Radius.circular(100),
                ),
              ),
              child: Icon(
                Icons.check_rounded,
                color: alreadyDone ? accentGreenColor : Colors.transparent,
              ),
            ),
            const SizedBox(width: 20),
            Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  "Desafio do dia",
                  style: GoogleFonts.playfairDisplay(
                    color: accentGreenColor,
                    fontSize: 20,
                    fontWeight: FontWeight.bold,
                  ),
                ),
                SizedBox(
                  width: MediaQuery.of(context).size.width * 0.7,
                  child: Text(
                    "Passear com o pet por pelo menos 10 minutos",
                    style: GoogleFonts.poppins(
                      fontWeight: FontWeight.w200,
                    ),
                  ),
                ),
              ],
            )
          ],
        ),
      ),
    );
  }
}

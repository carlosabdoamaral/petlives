import 'package:curved_navigation_bar/curved_navigation_bar.dart';
import 'package:flutter/material.dart';
import 'package:mobile/pages/community/community_page.dart';
import 'package:mobile/pages/donations/donations_page.dart';
import 'package:mobile/pages/feed/feed_page.dart';
import 'package:mobile/pages/map/map_page.dart';
import 'package:mobile/pages/settings/settings_page.dart';
import 'package:mobile/pages/store/store_page.dart';

class BottomNavBar extends StatefulWidget {
  const BottomNavBar({super.key});

  @override
  State<BottomNavBar> createState() => _BottomNavBarState();
}

class _BottomNavBarState extends State<BottomNavBar> {
  int _page = 0;
  final GlobalKey<CurvedNavigationBarState> _bottomNavigationKey = GlobalKey();

  @override
  Widget build(BuildContext context) {
    const pages = [
      FeedPage(),
      MapPage(),
      CommunityPage(),
      StorePage(),
      SettingsPage()
    ];

    return Scaffold(
      backgroundColor: const Color.fromRGBO(252, 244, 236, 1),
      bottomNavigationBar: Container(
        color: const Color.fromRGBO(104, 121, 107, 1),
        padding: const EdgeInsets.only(
          bottom: 20,
        ),
        child: CurvedNavigationBar(
          key: _bottomNavigationKey,
          height: 75.0,
          color: const Color.fromRGBO(104, 121, 107, 1),
          backgroundColor: const Color.fromRGBO(252, 244, 236, 1),
          items: const [
            Icon(
              Icons.home_rounded,
              size: 30,
              color: Colors.white,
            ),
            Icon(
              Icons.map_rounded,
              size: 30,
              color: Colors.white,
            ),
            Icon(
              Icons.group_rounded,
              size: 30,
              color: Colors.white,
            ),
            Icon(
              Icons.store_rounded,
              size: 30,
              color: Colors.white,
            ),
            Icon(
              Icons.settings,
              size: 30,
              color: Colors.white,
            ),
          ],
          animationCurve: Curves.easeInOut,
          animationDuration: const Duration(milliseconds: 300),
          onTap: (index) {
            setState(() {
              _page = index;
            });
          },
        ),
      ),
      body: pages[_page],
    );
  }
}

package com.example.robot

enum class RobotReaction {
  IDLE,
  HAPPY,
  WINK,
  HEART,
  EXCITED,
  CURIOUS,
  SURPRISED,
  AGITATED,
  DIZZY;

  fun nextTapReaction(): RobotReaction =
    when (this) {
      IDLE -> HAPPY
      HAPPY -> WINK
      WINK -> HEART
      HEART -> EXCITED
      EXCITED -> CURIOUS
      CURIOUS,
      SURPRISED,
      AGITATED,
      DIZZY -> HAPPY
    }
}

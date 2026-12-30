# Known quirks

This page lists odd behavior in Robocode that we know about and have left as it is on purpose. Robots may have been built around it, and most of them will never be compiled again. A change can affect how they fight, and with that their ranking in [LiteRumble](https://rumble.robowiki.net/), where new results are compared with results from earlier versions.

Bugs that no robot can depend on do not belong here. Please [report them](https://github.com/robo-code/robocode/issues), so they can be fixed. If you know of another quirk, or think that one of these should be changed, open an issue about it.

## `fire(0)` fires a bullet

- **What happens:** `fire()`, `setFire()`, `fireBullet()` and `setFireBullet()` raise a power below 0.1 to 0.1. This also applies to 0 and negative values, so `fire(0)` fires the smallest bullet and costs 0.1 energy.
- **What you might expect:** A power of 0 fires nothing.
- **Why it has not been changed:** A robot that calculates its power can end up with 0 or less and still fire. With a change it would stop firing in those turns.
- **For your robot:** Do not call a fire method when you do not want to fire.

## A robot that is a little late can lose a shot and its team messages

- **What happens:** A robot can use too much time in a turn, but be done before the battle wakes the robots for the next turn. The commands it gave are then replaced by its next ones before the battle has used them. Its moves and turns go on, as the next commands include what remains of them, but bullets and team messages in the replaced commands are never sent. The robot has a `Bullet` object for the shot, but no event ever tells what happened to it.
- **What you might expect:** The shot and the messages are used one turn later, or the robot is told that they were dropped.
- **Why it has not been changed:** The rule is that the actions of a skipped turn are not used. Keeping them would change the outcome of battles for slow robots.
- **For your robot:** `onSkippedTurn()` tells that the robot was late. Check the energy or the gun heat in the next turns to see whether a shot was fired, and do not depend on every team message being delivered.

## A robot is its own teammate

- **What happens:** `isTeammate()` returns `true` for the name of the robot itself. `getTeammates()` does not include the robot.
- **What you might expect:** Both methods treat the robot the same way.
- **Why it has not been changed:** Robots use `isTeammate()` to find out who not to shoot at, and some of them also ask about themselves. With another answer such a robot can take itself for an enemy. This happened to a robot from the RoboRumble on a system that answered `false`.
- **For your robot:** Compare the name with `getName()` if you need to tell the robot from its teammates.

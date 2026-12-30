#!/bin/sh
#
# Copyright (c) 2001-2026 Mathew A. Nelson and Robocode contributors
# All rights reserved. This program and the accompanying materials
# are made available under the terms of the Eclipse Public License v1.0
# which accompanies this distribution, and is available at
# https://robocode.sourceforge.io/license/epl-v10.html
#

#----------------------------------------------------------
# MeleeRumble
#----------------------------------------------------------

# Used for setting Java options
. ./set_java_options.sh
exit_code=$?

# Save present work directory (pwd)
pwd=$(pwd)

# Change directory to the directory where this script is located
cd "${0%/*}" || exit

if [ "$exit_code" -ne 100 ]; then
  # Run MeleeRumble. It ends with exit status 75 when it wants to be started again (see RESTART in meleerumble.txt)
  rumble_status=75
  while [ "$rumble_status" -eq 75 ]; do
    java \
      -cp "libs/*" \
      -Xmx1024M \
      -Xdock:name=MeleeRumble \
      -Xdock:icon=roborumble.ico \
      -XX:+IgnoreUnrecognizedVMOptions \
      "--add-opens=java.base/sun.net.www.protocol.jar=ALL-UNNAMED" \
      "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED" \
      -Drobocode.roborumble.restartable=true \
      roborumble.RoboRumbleAtHome \
      ./roborumble/meleerumble.txt
    rumble_status=$?
  done
fi

# Restore present work directory
cd "${pwd}" || exit

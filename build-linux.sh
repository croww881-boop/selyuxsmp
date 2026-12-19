#!/usr/bin/env bash
set -euo pipefail
mvn clean package
printf '\nJAR: target/SelyuXSmpCore-1.1.0.jar\n'

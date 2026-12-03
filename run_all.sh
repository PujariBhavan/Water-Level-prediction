#!/bin/bash
# Linux / Mac helper. Windows: run the commands in README.md manually.
(cd ml-service && pip install -r requirements.txt && python app.py) &
sleep 5
cd springboot-app && mvn spring-boot:run -Dspring-boot.run.profiles=h2

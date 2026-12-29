@echo off
echo Seeding sample shows into MongoDB...
if defined MONGODB_URI (
    mongosh "%MONGODB_URI%" --quiet --file "%~dp0src\main\resources\db\seed.js"
) else (
    docker exec flashticket-mongodb mongosh --quiet --file /seed.js
)
if errorlevel 1 (
    echo Failed to seed MongoDB. Check MONGODB_URI and mongosh, or ensure the local MongoDB container is healthy.
    exit /b 1
)
echo Sample shows seeded.

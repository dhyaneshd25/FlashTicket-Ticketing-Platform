@echo off
echo ======================================================================
echo           FlashTicket - MongoDB Seed and Demo Accounts
echo ======================================================================
call "%~dp0seed-show.bat"
if %ERRORLEVEL% equ 0 (
    echo.
    echo [SUCCESS] Sample shows seeded. Demo accounts are created when the app starts.
    echo.
    echo Default demo credentials:
    echo   - ADMIN:     admin@flashticket.com     / admin123
    echo   - ORGANIZER: organizer@flashticket.com / organizer123
    echo   - ORGANIZER: promoter@flashticket.com  / promoter123
    echo   - USER:      user@flashticket.com      / user123
    echo   - USER:      alice@flashticket.com     / password123
    echo ======================================================================
) else (
    echo.
    echo [ERROR] Failed to seed MongoDB. Check Docker and the MongoDB container.
)

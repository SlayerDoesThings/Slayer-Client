; Slayer Client Launcher setup (built with makensis)
Unicode true
!include "MUI2.nsh"
; edition: makensis -DDEV=1 for "Reliable Dev Client", nothing for the public "Reliable Client"
!ifdef DEV
  !define APP "Reliable Dev Client"
  !define REGKEY "ReliableDevClient"
  !define SETUPNAME "Reliable-Dev-Client-Setup.exe"
!else
  !define APP "Reliable Client"
  !define REGKEY "ReliableClient"
  !define SETUPNAME "Reliable-Client-Setup.exe"
!endif
!define EXE "${APP}.exe"
!ifndef VERSION
  !define VERSION "0.4.0"
!endif
Name "${APP}"
OutFile "..\dist\${SETUPNAME}"
InstallDir "$LOCALAPPDATA\Programs\${APP}"
InstallDirRegKey HKCU "Software\${REGKEY}" "Dir"
RequestExecutionLevel user
SetCompressor /SOLID lzma
BrandingText "${APP}"

VIProductVersion "${VERSION}.0"
VIAddVersionKey "ProductName" "${APP}"
VIAddVersionKey "FileDescription" "${APP} Setup"
VIAddVersionKey "FileVersion" "${VERSION}"
VIAddVersionKey "ProductVersion" "${VERSION}"
VIAddVersionKey "CompanyName" "Slayer"
VIAddVersionKey "LegalCopyright" ""

!define MUI_ICON "..\assets\icon.ico"
!define MUI_UNICON "..\assets\icon.ico"
!define MUI_WELCOMEFINISHPAGE_BITMAP "welcome.bmp"
!define MUI_UNWELCOMEFINISHPAGE_BITMAP "welcome.bmp"
!define MUI_HEADERIMAGE
!define MUI_HEADERIMAGE_RIGHT
!define MUI_HEADERIMAGE_BITMAP "header.bmp"
!define MUI_ABORTWARNING
!define MUI_WELCOMEPAGE_TITLE "${APP}"
!define MUI_WELCOMEPAGE_TEXT "This puts ${APP} on your PC.$\r$\n$\r$\nOpen it, press PLAY, and it installs Fabric + Reliable Client for Minecraft 26.3 by itself and starts the game.$\r$\n$\r$\nReliable Client is a toolkit for server operators and singleplayer - not a hack client.$\r$\n$\r$\nClick Next to continue."
!define MUI_FINISHPAGE_RUN "$INSTDIR\${EXE}"
!define MUI_FINISHPAGE_RUN_TEXT "Open ${APP}"

!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

Function .onInit
  ; close an open launcher so its files can be replaced
  nsExec::Exec 'taskkill /IM "${EXE}" /F'
!ifdef DEV
  nsExec::Exec 'taskkill /IM "Slayer-Client Launcher.exe" /F'
  nsExec::Exec 'taskkill /IM "Slayer Client Launcher.exe" /F'
!endif
FunctionEnd

; quiet update from inside the launcher (setup.exe /S): open the launcher again afterwards
Function .onInstSuccess
  IfSilent 0 +2
  Exec '"$INSTDIR\${EXE}"'
FunctionEnd

Section "Install"
!ifdef DEV
  ; the Dev edition replaces the old "Slayer Client Launcher": remove it so there's only one
  RMDir /r "$LOCALAPPDATA\Programs\Slayer-Client Launcher"
  RMDir /r "$LOCALAPPDATA\Programs\Slayer Client Launcher"
  Delete "$DESKTOP\Slayer-Client.lnk"
  Delete "$DESKTOP\Slayer Client.lnk"
  RMDir /r "$SMPROGRAMS\Slayer-Client"
  RMDir /r "$SMPROGRAMS\Slayer Client"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\SlayerClientLauncher"
  DeleteRegKey HKCU "Software\SlayerClientLauncher"
!endif
  SetOutPath "$INSTDIR"
  RMDir /r "$INSTDIR\resources"
  File /r "..\dist\win-unpacked\*.*"
  WriteUninstaller "$INSTDIR\Uninstall ${APP}.exe"
  CreateShortCut "$DESKTOP\${APP}.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0
  CreateDirectory "$SMPROGRAMS\${APP}"
  CreateShortCut "$SMPROGRAMS\${APP}\${APP}.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0
  CreateShortCut "$SMPROGRAMS\${APP}\Uninstall.lnk" "$INSTDIR\Uninstall ${APP}.exe"
  WriteRegStr HKCU "Software\${REGKEY}" "Dir" "$INSTDIR"
  !define UK "Software\Microsoft\Windows\CurrentVersion\Uninstall\${REGKEY}"
  WriteRegStr HKCU "${UK}" "DisplayName" "${APP}"
  WriteRegStr HKCU "${UK}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UK}" "Publisher" "Slayer"
  WriteRegStr HKCU "${UK}" "DisplayIcon" "$INSTDIR\${EXE}"
  WriteRegStr HKCU "${UK}" "UninstallString" '"$INSTDIR\Uninstall ${APP}.exe"'
  WriteRegDWORD HKCU "${UK}" "NoModify" 1
  WriteRegDWORD HKCU "${UK}" "NoRepair" 1
SectionEnd

Section "Uninstall"
  nsExec::Exec 'taskkill /IM "${EXE}" /F'
  Delete "$DESKTOP\${APP}.lnk"
  RMDir /r "$SMPROGRAMS\${APP}"
  RMDir /r "$INSTDIR"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\${REGKEY}"
  DeleteRegKey HKCU "Software\${REGKEY}"
  ; your Minecraft, mods and worlds are left alone
SectionEnd

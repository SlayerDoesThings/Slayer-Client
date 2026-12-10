; Slayer Client Launcher setup (built with makensis)
Unicode true
!include "MUI2.nsh"
!define APP "Slayer Client Launcher"
!define EXE "Slayer Client Launcher.exe"
!ifndef VERSION
  !define VERSION "0.3.0"
!endif
Name "${APP}"
OutFile "..\dist\Slayer-Client-Launcher-Setup.exe"
InstallDir "$LOCALAPPDATA\Programs\Slayer Client Launcher"
InstallDirRegKey HKCU "Software\SlayerClientLauncher" "Dir"
RequestExecutionLevel user
SetCompressor /SOLID lzma
BrandingText "Slayer Client"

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
!define MUI_WELCOMEPAGE_TITLE "Slayer Client Launcher"
!define MUI_WELCOMEPAGE_TEXT "This puts the Slayer Client Launcher on your PC.$\r$\n$\r$\nOpen it, press PLAY, and it installs Fabric + Slayer-Client for Minecraft 26.3 by itself, then opens Minecraft with Slayer-Client selected.$\r$\n$\r$\nClick Next to continue."
!define MUI_FINISHPAGE_RUN "$INSTDIR\${EXE}"
!define MUI_FINISHPAGE_RUN_TEXT "Open Slayer Client Launcher"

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
  nsExec::Exec 'taskkill /IM "Slayer-Client Launcher.exe" /F'
FunctionEnd

; quiet update from inside the launcher (setup.exe /S): open the launcher again afterwards
Function .onInstSuccess
  IfSilent 0 +2
  Exec '"$INSTDIR\${EXE}"'
FunctionEnd

Section "Install"
  ; old name (Slayer-Client Launcher): remove it so there's only one
  StrCmp "$INSTDIR" "$LOCALAPPDATA\Programs\Slayer-Client Launcher" +2 0
  RMDir /r "$LOCALAPPDATA\Programs\Slayer-Client Launcher"
  Delete "$INSTDIR\Slayer-Client Launcher.exe"
  Delete "$INSTDIR\Uninstall Slayer-Client Launcher.exe"
  Delete "$DESKTOP\Slayer-Client.lnk"
  RMDir /r "$SMPROGRAMS\Slayer-Client"
  SetOutPath "$INSTDIR"
  RMDir /r "$INSTDIR\resources"
  File /r "..\dist\win-unpacked\*.*"
  WriteUninstaller "$INSTDIR\Uninstall Slayer Client Launcher.exe"
  CreateShortCut "$DESKTOP\Slayer Client.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0
  CreateDirectory "$SMPROGRAMS\Slayer Client"
  CreateShortCut "$SMPROGRAMS\Slayer Client\Slayer Client.lnk" "$INSTDIR\${EXE}" "" "$INSTDIR\${EXE}" 0
  CreateShortCut "$SMPROGRAMS\Slayer Client\Uninstall.lnk" "$INSTDIR\Uninstall Slayer Client Launcher.exe"
  WriteRegStr HKCU "Software\SlayerClientLauncher" "Dir" "$INSTDIR"
  !define UK "Software\Microsoft\Windows\CurrentVersion\Uninstall\SlayerClientLauncher"
  WriteRegStr HKCU "${UK}" "DisplayName" "${APP}"
  WriteRegStr HKCU "${UK}" "DisplayVersion" "${VERSION}"
  WriteRegStr HKCU "${UK}" "Publisher" "Slayer"
  WriteRegStr HKCU "${UK}" "DisplayIcon" "$INSTDIR\${EXE}"
  WriteRegStr HKCU "${UK}" "UninstallString" '"$INSTDIR\Uninstall Slayer Client Launcher.exe"'
  WriteRegDWORD HKCU "${UK}" "NoModify" 1
  WriteRegDWORD HKCU "${UK}" "NoRepair" 1
SectionEnd

Section "Uninstall"
  nsExec::Exec 'taskkill /IM "${EXE}" /F'
  Delete "$DESKTOP\Slayer Client.lnk"
  RMDir /r "$SMPROGRAMS\Slayer Client"
  RMDir /r "$INSTDIR"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\SlayerClientLauncher"
  DeleteRegKey HKCU "Software\SlayerClientLauncher"
  ; your Minecraft, mods and worlds are left alone
SectionEnd

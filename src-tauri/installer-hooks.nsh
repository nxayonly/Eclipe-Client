!define MUI_CUSTOMFUNCTION_GUIINIT EclipeSetDefaultInstallDirectory

; Silent installs skip the GUI callback. Run before Tauri sets the output path
; so Windows does not create an unused installation directory for them.
Section "-Eclipe default install directory"
  ${If} ${Silent}
    Call EclipeSetDefaultInstallDirectory
  ${EndIf}
SectionEnd

; Tauri has declared the command-line and update variables by this hook.
!macro NSIS_HOOK_PREFINISHPAGE
  Function EclipeSetDefaultInstallDirectory
    ${If} $CmdLineInstallDir == ""
    ${AndIf} $UpdateMode <> 1
      StrCpy $INSTDIR "$APPDATA\EclipeClient\app"
    ${EndIf}
  FunctionEnd
!macroend

!macro NSIS_HOOK_POSTINSTALL
  Call CreateOrUpdateDesktopShortcut
!macroend

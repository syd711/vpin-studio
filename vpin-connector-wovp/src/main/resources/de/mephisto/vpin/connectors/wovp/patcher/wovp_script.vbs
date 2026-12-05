' ============================================================
' WoVP Telemetry v2.0 (objets de la table + ball in hand)
' Bloc universel injecte automatiquement par WoVP_Patcher.
' Necessite DEUX Timer natifs :
'   - WoVP_Timer      : Interval=1000, Enabled=True
'   - WoVP_FastTimer  : Interval=50,   Enabled=True
' ============================================================

Const WoVP_LogDir = "C:\vpin_logs\"
Const WoVP_TickInterval = 1000
Const WoVP_LogEveryNTicks = 5
Const WoVP_IdleThresholdTicks = 6
Const WoVP_SwitchScanMax = 120

Dim WoVP_TickCount
Dim WoVP_InternalTimeMs
Dim WoVP_LastScore
Dim WoVP_LastBallRemaining
Dim WoVP_BallsConfigured
Dim WoVP_TableName
Dim WoVP_RomName
Dim WoVP_LogFileName
Dim WoVP_Initialized
Dim WoVP_LastSwitchStates()
Dim WoVP_SwitchTransitionsWindow
Dim WoVP_IdleTickCount
Dim WoVP_IdleStartTime
Dim WoVP_InIdle
Dim WoVP_EventCounters
Dim WoVP_PendingEvents
Dim WoVP_LastSystemTime
Dim WoVP_TimeAnomalyCount
Dim WoVP_LastStartButtonState
Dim WoVP_StartButtonIndex

WoVP_TickCount = 0
WoVP_InternalTimeMs = 0
WoVP_LastScore = "unknown"
WoVP_LastBallRemaining = "unknown"
WoVP_BallsConfigured = "unknown"
WoVP_TableName = "unknown"
WoVP_RomName = "unknown"
WoVP_LogFileName = ""
WoVP_Initialized = False
WoVP_SwitchTransitionsWindow = 0
WoVP_IdleTickCount = 0
WoVP_IdleStartTime = 0
WoVP_InIdle = False
WoVP_LastSystemTime = 0
WoVP_TimeAnomalyCount = 0
WoVP_LastStartButtonState = False
WoVP_StartButtonIndex = -1
Set WoVP_EventCounters = CreateObject("Scripting.Dictionary")
Set WoVP_PendingEvents = CreateObject("Scripting.Dictionary")
ReDim WoVP_LastSwitchStates(WoVP_SwitchScanMax)

Sub WoVP_Timer_Timer()
    On Error Resume Next

    WoVP_TickCount = WoVP_TickCount + 1
    WoVP_InternalTimeMs = WoVP_InternalTimeMs + WoVP_TickInterval

    If Not WoVP_Initialized Then
        WoVP_Initialize
    End If

    If Not WoVP_Initialized Then
        Exit Sub
    End If

    WoVP_CheckTimeAnomaly
    WoVP_ScanSwitches
    WoVP_ReadScore
    WoVP_ReadBallRemaining

    If WoVP_IdleTickCount >= WoVP_IdleThresholdTicks Then
        If Not WoVP_InIdle Then
            WoVP_InIdle = True
            WoVP_IdleStartTime = WoVP_InternalTimeMs
        End If
    Else
        If WoVP_InIdle Then
            Dim idleDuration
            idleDuration = (WoVP_InternalTimeMs - WoVP_IdleStartTime) \ 1000
            WoVP_WriteLog "IDLE|duration=" & idleDuration & "|score=" & WoVP_LastScore
            WoVP_InIdle = False
        End If
    End If

    If WoVP_TickCount Mod WoVP_LogEveryNTicks = 0 Then
        WoVP_WriteTickLog
    End If

    On Error Goto 0
End Sub

Sub WoVP_FastTimer_Timer()
    On Error Resume Next
    If WoVP_Initialized Then
        WoVP_CheckStartButton
        WoVP_BIH_Check
    End If
    On Error Goto 0
End Sub

Sub WoVP_Initialize()
    On Error Resume Next

    WoVP_RomName = "norom"
    WoVP_RomName = Controller.GameName
    If WoVP_RomName = "" Then WoVP_RomName = "norom"

    WoVP_TableName = WoVP_RomName

    WoVP_BallsConfigured = WoVP_ReadBallsConfigured()

    Dim timestamp
    timestamp = WoVP_Timestamp()
    WoVP_LogFileName = WoVP_LogDir & "WoVP_" & WoVP_Sanitize(WoVP_TableName) & "_" & timestamp & ".log"

    CreateObject("Scripting.FileSystemObject").CreateFolder WoVP_LogDir

    WoVP_WriteLog "WOVP-LOG-V1"
    WoVP_WriteLog "GAME_START|table=" & WoVP_TableName & "|rom=" & WoVP_RomName & "|balls_configured=" & WoVP_BallsConfigured
    WoVP_WriteLog "PATCH|script=2.0|bih=1"
    WoVP_WriteEnv

    WoVP_Initialized = True

    On Error Goto 0
End Sub

Function WoVP_ReadBallsConfigured()
    Dim v
    v = "unknown"
    On Error Resume Next
    v = Controller.BallsPerGame
    If IsEmpty(v) Or v = "" Or v = 0 Then v = BallsPerGame
    If IsEmpty(v) Or v = "" Or v = 0 Then v = 3
    On Error Goto 0
    WoVP_ReadBallsConfigured = v
End Function

Sub WoVP_ReadScore()
    On Error Resume Next
    Dim v
    v = ""
    v = Controller.Score
    If IsEmpty(v) Or v = "" Then v = Score
    If IsEmpty(v) Or v = "" Then v = PlayerScore
    If IsEmpty(v) Or v = "" Then
        WoVP_LastScore = "unknown"
    Else
        WoVP_LastScore = v
    End If
    On Error Goto 0
End Sub

Sub WoVP_ReadBallRemaining()
    On Error Resume Next
    Dim v
    v = ""
    v = Controller.BallsRemaining
    If IsEmpty(v) Or v = "" Then v = BallsRemaining
    If IsEmpty(v) Or v = "" Then v = Balls
    If IsEmpty(v) Or v = "" Then
        WoVP_LastBallRemaining = "unknown"
    Else
        WoVP_LastBallRemaining = v
    End If
    On Error Goto 0
End Sub

Sub WoVP_ScanSwitches()
    On Error Resume Next
    Dim i, state, prev, transitions
    transitions = 0
    For i = 0 To WoVP_SwitchScanMax
        state = -1
        state = Controller.Switch(i)
        If Not IsEmpty(state) Then
            prev = WoVP_LastSwitchStates(i)
            If prev <> state Then
                transitions = transitions + 1
                WoVP_LastSwitchStates(i) = state
            End If
        End If
    Next
    WoVP_SwitchTransitionsWindow = WoVP_SwitchTransitionsWindow + transitions

    If transitions = 0 Then
        WoVP_IdleTickCount = WoVP_IdleTickCount + 1
    Else
        WoVP_IdleTickCount = 0
    End If
    On Error Goto 0
End Sub

Sub WoVP_CheckStartButton()
    On Error Resume Next
    Dim rawState, boolState

    If WoVP_StartButtonIndex = -1 Then
        WoVP_StartButtonIndex = WoVP_GetStartButtonIndex()
    End If

    If WoVP_StartButtonIndex = -1 Then
        Exit Sub
    End If

    rawState = Controller.Switch(WoVP_StartButtonIndex)
    boolState = Not (rawState = False Or rawState = 0 Or IsEmpty(rawState))

    If boolState And Not WoVP_LastStartButtonState Then
        WoVP_WriteLog "EVENT|START_BUTTON_PRESSED|time=" & (WoVP_InternalTimeMs \ 1000)
    End If

    WoVP_LastStartButtonState = boolState
    On Error Goto 0
End Sub

Function WoVP_GetStartButtonIndex()
    Dim idx
    idx = -1
    On Error Resume Next
    idx = swStartButton
    If Err.Number <> 0 Or idx = -1 Then
        Err.Clear
        idx = swStartButtonX
    End If
    If Err.Number <> 0 Or idx = -1 Then
        Err.Clear
        idx = -1
    End If
    On Error Goto 0
    WoVP_GetStartButtonIndex = idx
End Function

Sub WoVP_CheckTimeAnomaly()
    On Error Resume Next
    Dim nowSys
    nowSys = Timer()
    If WoVP_LastSystemTime > 0 Then
        Dim deltaSys, expected, ecart
        deltaSys = nowSys - WoVP_LastSystemTime
        If deltaSys < 0 Then deltaSys = deltaSys + 86400
        expected = WoVP_TickInterval / 1000
        ecart = Abs(deltaSys - expected)
        If ecart > (expected * 0.5) Then
            WoVP_TimeAnomalyCount = WoVP_TimeAnomalyCount + 1
        Else
            WoVP_TimeAnomalyCount = 0
        End If
        If WoVP_TimeAnomalyCount >= 5 Then
            WoVP_WriteLog "WARNING|TIME_ANOMALY|delta=" & FormatNumber(deltaSys, 3)
            WoVP_TimeAnomalyCount = 0
        End If
    End If
    WoVP_LastSystemTime = nowSys
    On Error Goto 0
End Sub

Sub WoVP_WriteTickLog()
    On Error Resume Next
    Dim line, k
    line = "TICK|time=" & (WoVP_InternalTimeMs \ 1000) & _
           "|score=" & WoVP_LastScore & _
           "|balls_remaining=" & WoVP_LastBallRemaining & _
           "|switches=" & WoVP_SwitchTransitionsWindow
    WoVP_WriteLog line
    WoVP_BIH_Flush

    For Each k In WoVP_PendingEvents.Keys
        WoVP_WriteLog "EVENT|" & k & "=" & WoVP_PendingEvents(k)
    Next
    WoVP_PendingEvents.RemoveAll

    WoVP_SwitchTransitionsWindow = 0
    On Error Goto 0
End Sub

Sub WoVP_CountEvent(eventName)
    On Error Resume Next
    If WoVP_EventCounters.Exists(eventName) Then
        WoVP_EventCounters(eventName) = WoVP_EventCounters(eventName) + 1
    Else
        WoVP_EventCounters.Add eventName, 1
    End If
    If WoVP_PendingEvents.Exists(eventName) Then
        WoVP_PendingEvents(eventName) = WoVP_PendingEvents(eventName) + 1
    Else
        WoVP_PendingEvents.Add eventName, 1
    End If
    On Error Goto 0
End Sub

Sub WoVP_WriteLog(content)
    On Error Resume Next
    If WoVP_LogFileName = "" Then Exit Sub
    Dim oFile, b64
    b64 = WoVP_Base64(content)

    Set oFile = CreateObject("Scripting.FileSystemObject").OpenTextFile(WoVP_LogFileName, 8, True)
    If Err.Number <> 0 Then
        Err.Clear
        Exit Sub
    End If

    oFile.WriteLine b64
    oFile.Close
    Set oFile = Nothing
    On Error Goto 0
End Sub

Function WoVP_Base64(s)
    Dim i, c, b, out
    Dim chars
    chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    out = ""
    For i = 1 To Len(s) Step 3
        b = Asc(Mid(s, i, 1))
        If i + 1 <= Len(s) Then b = b * 256 + Asc(Mid(s, i + 1, 1)) Else b = b * 256
        If i + 2 <= Len(s) Then b = b * 256 + Asc(Mid(s, i + 2, 1)) Else b = b * 256
        out = out & Mid(chars, ((b \ 262144) Mod 64) + 1, 1)
        out = out & Mid(chars, ((b \ 4096) Mod 64) + 1, 1)
        If i + 1 <= Len(s) Then out = out & Mid(chars, ((b \ 64) Mod 64) + 1, 1) Else out = out & "="
        If i + 2 <= Len(s) Then out = out & Mid(chars, (b Mod 64) + 1, 1) Else out = out & "="
    Next
    WoVP_Base64 = out
End Function

Function WoVP_Timestamp()
    Dim d
    d = Now()
    WoVP_Timestamp = Year(d) & Right("0" & Month(d), 2) & Right("0" & Day(d), 2) & "_" & _
                     Right("0" & Hour(d), 2) & Right("0" & Minute(d), 2) & Right("0" & Second(d), 2)
End Function

Function WoVP_Sanitize(s)
    Dim i, c, out
    out = ""
    For i = 1 To Len(s)
        c = Mid(s, i, 1)
        If (c >= "A" And c <= "Z") Or (c >= "a" And c <= "z") Or (c >= "0" And c <= "9") Or c = "_" Then
            out = out & c
        Else
            out = out & "_"
        End If
    Next
    WoVP_Sanitize = out
End Function

' ---- WoVP Env ----
Function WoVP_EnvVal(o, p)
    On Error Resume Next
    Dim v
    v = Eval("o." & p)
    If Err.Number <> 0 Then
        WoVP_EnvVal = "-"
    ElseIf VarType(v) = vbBoolean Then
        If v Then WoVP_EnvVal = "1" Else WoVP_EnvVal = "0"
    ElseIf IsNumeric(v) Then
        WoVP_EnvVal = CStr(Round(v))
    Else
        WoVP_EnvVal = CStr(v)
    End If
    Err.Clear
End Function

Sub WoVP_WriteEnv()
    On Error Resume Next
    If WoVP_LogFileName = "" Then Exit Sub
    Dim o, t, c, n, nb, k, i, p, l, som, oFile, types, lignes, props, nn, nb2, noms
    Set types = CreateObject("Scripting.Dictionary")
    Set lignes = CreateObject("Scripting.Dictionary")
    Set noms = CreateObject("Scripting.Dictionary")
    props = Array("HeightBottom","HeightTop","X","Y","Z","Size_X","Size_Y","Size_Z")
    n = 0 : nb = 0 : nn = 0 : nb2 = 0
    For Each o In GetElements
        n = n + 1
        t = TypeName(o)
        If types.Exists(t) Then types(t) = types(t) + 1 Else types.Add t, 1
        c = WoVP_EnvVal(o, "Collidable")
        If c <> "0" And InStr("|Light|Flasher|Decal|Textbox|DispReel|LightSeq|", "|" & t & "|") = 0 Then
            l = "CFG|" & t & "|" & WoVP_EnvVal(o, "Name") & "|c=" & c
            For Each p In props
                l = l & "|" & WoVP_EnvVal(o, p)
            Next
            nb = nb + 1
            lignes.Add nb, l
        Else
            nn = nn + 1
            If nn Mod 40 = 1 Then
                nb2 = nb2 + 1
                noms.Add nb2, "CFN|" & t & ":" & WoVP_EnvVal(o, "Name")
            Else
                noms(nb2) = noms(nb2) & ";" & t & ":" & WoVP_EnvVal(o, "Name")
            End If
        End If
    Next
    som = "ENV|v=2|count=" & n & "|listed=" & nb & "|types="
    For Each k In types.Keys
        som = som & k & ":" & types(k) & ","
    Next
    Set oFile = CreateObject("Scripting.FileSystemObject").OpenTextFile(WoVP_LogFileName, 8, True)
    If Err.Number <> 0 Then Err.Clear : Exit Sub
    oFile.WriteLine WoVP_Base64(som)
    For i = 1 To nb
        oFile.WriteLine WoVP_Base64(lignes(i))
    Next
    For i = 1 To nb2
        oFile.WriteLine WoVP_Base64(noms(i))
    Next
    oFile.Close
End Sub

' ============================================================
' WoVP v2.0 - Detection "ball in hand" (bille tenue a la souris)
' Appele par WoVP_FastTimer (~20 fois par seconde).
' Tout est calcule en memoire. Les lignes BIH en attente sont
' ecrites en une seule fois, avec la ligne TICK existante
' (toutes les 5 s) : aucun acces disque supplementaire.
' Une partie sans signe n'ecrit rien de plus qu'en v1.1.
'
' Signes :
'  - clamp  : vitesse X ou Y exactement a +/-20 (plafond de VPX
'             quand la bille suit la souris).
'             n>=2 releves de suite -> lvl=red ; n=1 -> lvl=check
'  - frozen : bille immobile alors que sa vitesse dit qu'elle roule,
'             pendant >=3 releves -> lvl=check
' Format : BIH|time=<s>|ball=<id>|type=<clamp|frozen>|n=<releves>|lvl=<red|check>|x=..|y=..
' ============================================================
Const WoVP_BIH_Clamp = 20
Const WoVP_BIH_Tol = 0.005
Const WoVP_BIH_Slots = 32
Dim WoVP_BIH_Ids, WoVP_BIH_Used, WoVP_BIH_Pending, WoVP_BIH_Frame
Dim WoVP_BIH_ID(32), WoVP_BIH_Seen(32), WoVP_BIH_PX(32), WoVP_BIH_PY(32), WoVP_BIH_Cl(32), WoVP_BIH_Fz(32)
Dim WoVP_BIH_T(32), WoVP_BIH_X(32), WoVP_BIH_Y(32), WoVP_BIH_FT(32), WoVP_BIH_FX(32), WoVP_BIH_FY(32)
Set WoVP_BIH_Ids = CreateObject("Scripting.Dictionary")
WoVP_BIH_Used = 0 : WoVP_BIH_Pending = "" : WoVP_BIH_Frame = 0

Sub WoVP_BIH_Check()
    On Error Resume Next
    Dim bs, b, i, n, k, vx, vy, x, y, dx, dy
    WoVP_BIH_Frame = WoVP_BIH_Frame + 1
    bs = Empty
    bs = GetBalls
    n = 0
    If IsArray(bs) Then n = UBound(bs) + 1
    For i = 0 To n - 1
        Set b = bs(i)
        k = WoVP_BIH_Slot(b.ID)
        If k >= 0 Then
            WoVP_BIH_Seen(k) = WoVP_BIH_Frame
            vx = b.VelX : vy = b.VelY : x = b.X : y = b.Y
            ' --- clamp a +/-20
            If Abs(Abs(vx) - WoVP_BIH_Clamp) < WoVP_BIH_Tol Or Abs(Abs(vy) - WoVP_BIH_Clamp) < WoVP_BIH_Tol Then
                If WoVP_BIH_Cl(k) = 0 Then WoVP_BIH_T(k) = WoVP_InternalTimeMs \ 1000 : WoVP_BIH_X(k) = x : WoVP_BIH_Y(k) = y
                WoVP_BIH_Cl(k) = WoVP_BIH_Cl(k) + 1
            ElseIf WoVP_BIH_Cl(k) > 0 Then
                WoVP_BIH_Close k
            End If
            ' --- figee alors que la vitesse dit qu'elle roule
            dx = x - WoVP_BIH_PX(k) : dy = y - WoVP_BIH_PY(k)
            If (vx * vx + vy * vy) > 2.25 And (dx * dx + dy * dy) < 0.25 Then
                If WoVP_BIH_Fz(k) = 0 Then WoVP_BIH_FT(k) = WoVP_InternalTimeMs \ 1000 : WoVP_BIH_FX(k) = x : WoVP_BIH_FY(k) = y
                WoVP_BIH_Fz(k) = WoVP_BIH_Fz(k) + 1
            ElseIf WoVP_BIH_Fz(k) > 0 Then
                WoVP_BIH_CloseFz k
            End If
            WoVP_BIH_PX(k) = x : WoVP_BIH_PY(k) = y
        End If
    Next
    On Error Goto 0
End Sub

' Emplacement memoire d'une bille. Si tout est pris, on recycle
' celui d'une bille disparue (pas vue au releve precedent).
Function WoVP_BIH_Slot(id)
    Dim k, j
    If WoVP_BIH_Ids.Exists(id) Then
        WoVP_BIH_Slot = WoVP_BIH_Ids(id)
        Exit Function
    End If
    k = -1
    If WoVP_BIH_Used < WoVP_BIH_Slots Then
        k = WoVP_BIH_Used
        WoVP_BIH_Used = WoVP_BIH_Used + 1
    Else
        For j = 0 To WoVP_BIH_Slots - 1
            If WoVP_BIH_Seen(j) < WoVP_BIH_Frame - 1 Then
                If WoVP_BIH_Cl(j) > 0 Then WoVP_BIH_Close j
                If WoVP_BIH_Fz(j) > 0 Then WoVP_BIH_CloseFz j
                WoVP_BIH_Ids.Remove WoVP_BIH_ID(j)
                k = j
                Exit For
            End If
        Next
    End If
    If k >= 0 Then
        WoVP_BIH_Ids.Add id, k
        WoVP_BIH_ID(k) = id
        WoVP_BIH_Cl(k) = 0 : WoVP_BIH_Fz(k) = 0
        WoVP_BIH_PX(k) = -9999 : WoVP_BIH_PY(k) = -9999
    End If
    WoVP_BIH_Slot = k
End Function

Sub WoVP_BIH_Close(k)
    Dim lvl
    If WoVP_BIH_Cl(k) >= 2 Then lvl = "red" Else lvl = "check"
    WoVP_BIH_Pending = WoVP_BIH_Pending & "BIH|time=" & WoVP_BIH_T(k) & "|ball=" & WoVP_BIH_ID(k) & "|type=clamp|n=" & WoVP_BIH_Cl(k) & _
        "|lvl=" & lvl & "|x=" & Int(WoVP_BIH_X(k)) & "|y=" & Int(WoVP_BIH_Y(k)) & vbLf
    WoVP_BIH_Cl(k) = 0
End Sub

Sub WoVP_BIH_CloseFz(k)
    If WoVP_BIH_Fz(k) >= 3 Then
        WoVP_BIH_Pending = WoVP_BIH_Pending & "BIH|time=" & WoVP_BIH_FT(k) & "|ball=" & WoVP_BIH_ID(k) & "|type=frozen|n=" & WoVP_BIH_Fz(k) & _
            "|lvl=check|x=" & Int(WoVP_BIH_FX(k)) & "|y=" & Int(WoVP_BIH_FY(k)) & vbLf
    End If
    WoVP_BIH_Fz(k) = 0
End Sub

' Appele par WoVP_WriteTickLog (ecriture existante toutes les 5 s).
' Cloture les series des billes disparues, puis ecrit les lignes
' en attente en une seule ouverture de fichier.
Sub WoVP_BIH_Flush()
    On Error Resume Next
    Dim j, lines, i, oFile
    For j = 0 To WoVP_BIH_Used - 1
        If WoVP_BIH_Seen(j) < WoVP_BIH_Frame - 1 Then
            If WoVP_BIH_Cl(j) > 0 Then WoVP_BIH_Close j
            If WoVP_BIH_Fz(j) > 0 Then WoVP_BIH_CloseFz j
        End If
    Next
    If WoVP_BIH_Pending = "" Then Exit Sub
    If WoVP_LogFileName = "" Then Exit Sub
    lines = Split(WoVP_BIH_Pending, vbLf)
    WoVP_BIH_Pending = ""
    Set oFile = CreateObject("Scripting.FileSystemObject").OpenTextFile(WoVP_LogFileName, 8, True)
    If Err.Number <> 0 Then Err.Clear : Exit Sub
    For i = 0 To UBound(lines)
        If lines(i) <> "" Then oFile.WriteLine WoVP_Base64(lines(i))
    Next
    oFile.Close
    Set oFile = Nothing
    On Error Goto 0
End Sub

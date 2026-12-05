<# 
.SYNOPSIS
    Script PowerShell pour importer les tâches d'astreinte depuis un CSV vers GLPI

.DESCRIPTION
    Ce script lit un fichier CSV exporté depuis l'application Astreintyzer,
    demande les identifiants GLPI, vérifie la connexion, puis pour chaque tâche
    propose de créer un ticket GLPI ou de l'ignorer.

.PARAMETER CsvPath
    Chemin vers le fichier CSV d'export (défaut: demande via dialogue)

.PARAMETER GlpiUrl
    URL de l'API GLPI (ex: https://glpi.monsite.fr/apirest.php)

.NOTES
    Auteur: Thomas Giacomelli
    Date: 2025
#>

#region Configuration par défaut
$DefaultGlpiUrl = "https://glpi.votre-domaine.fr/apirest.php"
$AppToken = "VOTRE_APP_TOKEN_GLPI_ICI"  # À configurer dans GLPI : Configuration > Général > API
#endregion

#region Chargement des assemblies pour les fenêtres WPF
Add-Type -AssemblyName PresentationFramework
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
#endregion

#region Fonctions utilitaires

function Show-MessageBox {
    param(
        [string]$Message,
        [string]$Title = "Astreintyzer → GLPI",
        [System.Windows.MessageBoxButton]$Button = 'OK',
        [System.Windows.MessageBoxImage]$Icon = 'Information'
    )
    [System.Windows.MessageBox]::Show($Message, $Title, $Button, $Icon)
}

function Show-QuestionBox {
    param(
        [string]$Message,
        [string]$Title = "Confirmation",
        [System.Windows.MessageBoxButton]$Button = 'YesNo',
        [System.Windows.MessageBoxImage]$Icon = 'Question'
    )
    return [System.Windows.MessageBox]::Show($Message, $Title, $Button, $Icon)
}

function Select-CsvFile {
    $dialog = New-Object System.Windows.Forms.OpenFileDialog
    $dialog.Title = "Sélectionner le fichier CSV d'export Astreintyzer"
    $dialog.Filter = "Fichiers CSV (*.csv)|*.csv|Tous les fichiers (*.*)|*.*"
    $dialog.InitialDirectory = [Environment]::GetFolderPath('MyDocuments')
    if ($dialog.ShowDialog() -eq 'OK') {
        return $dialog.FileName
    }
    return $null
}

function Get-GlpiCredentials {
    # Fenêtre WPF pour saisir les identifiants
    $xaml = @"
<Window xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation"
        xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"
        Title="Connexion GLPI" Height="300" Width="450"
        WindowStartupLocation="CenterScreen" ResizeMode="NoResize">
    <Grid Margin="20">
        <Grid.RowDefinitions>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="*"/>
            <RowDefinition Height="Auto"/>
        </Grid.RowDefinitions>
        <Grid.ColumnDefinitions>
            <ColumnDefinition Width="Auto"/>
            <ColumnDefinition Width="*"/>
        </Grid.ColumnDefinitions>
        
        <TextBlock Grid.Row="0" Grid.ColumnSpan="2" Text="Connexion à GLPI" FontSize="18" FontWeight="Bold" Margin="0,0,0,20"/>
        
        <TextBlock Grid.Row="1" Grid.Column="0" Text="URL GLPI (API):" VerticalAlignment="Center" Margin="0,5"/>
        <TextBox Grid.Row="1" Grid.Column="1" x:Name="txtUrl" Margin="0,5" Padding="5"/>
        
        <TextBlock Grid.Row="2" Grid.Column="0" Text="User Token:" VerticalAlignment="Center" Margin="0,5"/>
        <PasswordBox Grid.Row="2" Grid.Column="1" x:Name="txtUserToken" Margin="0,5" Padding="5"/>
        
        <TextBlock Grid.Row="3" Grid.Column="0" Text="App Token:" VerticalAlignment="Center" Margin="0,5"/>
        <PasswordBox Grid.Row="3" Grid.Column="1" x:Name="txtAppToken" Margin="0,5" Padding="5"/>
        
        <CheckBox Grid.Row="4" Grid.ColumnSpan="2" x:Name="chkSaveTokens" Content="Mémoriser les tokens (fichier local chiffré)" Margin="0,10,0,0"/>
        
        <StackPanel Grid.Row="6" Orientation="Horizontal" HorizontalAlignment="Right">
            <Button x:Name="btnCancel" Content="Annuler" Width="100" Margin="5" IsCancel="True"/>
            <Button x:Name="btnOk" Content="Se connecter" Width="100" Margin="5" IsDefault="True"/>
        </StackPanel>
    </Grid>
</Window>
"@

    $window = [Windows.Markup.XamlReader]::Load((New-Object System.Xml.XmlNodeReader ($xaml)))
    $txtUrl = $window.FindName("txtUrl")
    $txtUserToken = $window.FindName("txtUserToken")
    $txtAppToken = $window.FindName("txtAppToken")
    $chkSaveTokens = $window.FindName("chkSaveTokens")
    $btnOk = $window.FindName("btnOk")
    $btnCancel = $window.FindName("btnCancel")

    # Pré-remplir l'URL par défaut
    $txtUrl.Text = $global:DefaultGlpiUrl

    $result = $window.ShowDialog()
    if ($result -eq $true) {
        return @{
            Url = $txtUrl.Text.Trim()
            UserToken = $txtUserToken.Password
            AppToken = $txtAppToken.Password
            SaveTokens = $chkSaveTokens.IsChecked.Value
        }
    }
    return $null
}

function Test-GlpiConnection {
    param(
        [string]$Url,
        [string]$UserToken,
        [string]$AppToken
    )
    
    try {
        $headers = @{
            "Authorization" = "user_token $UserToken"
            "App-Token" = $AppToken
            "Content-Type" = "application/json"
        }
        
        $response = Invoke-RestMethod -Uri "$Url/initSession" -Method GET -Headers $headers -TimeoutSec 10
        
        if ($response.session_token) {
            return @{
                Success = $true
                SessionToken = $response.session_token
                User = $response
            }
        }
        return @{ Success = $false; Error = "Réponse inattendue de l'API" }
    }
    catch {
        return @{ Success = $false; Error = $_.Exception.Message }
    }
}

function Invoke-GlpiApi {
    param(
        [string]$Url,
        [string]$SessionToken,
        [string]$AppToken,
        [string]$Endpoint,
        [string]$Method = "GET",
        [object]$Body = $null
    )
    
    $headers = @{
        "Session-Token" = $SessionToken
        "App-Token" = $AppToken
        "Content-Type" = "application/json"
    }
    
    try {
        if ($Body) {
            $jsonBody = $Body | ConvertTo-Json -Depth 5 -Compress
            return Invoke-RestMethod -Uri "$Url$Endpoint" -Method $Method -Headers $headers -Body $jsonBody -TimeoutSec 30
        }
        else {
            return Invoke-RestMethod -Uri "$Url$Endpoint" -Method $Method -Headers $headers -TimeoutSec 30
        }
    }
    catch {
        Write-Error "Erreur API GLPI ($Method $Endpoint): $($_.Exception.Message)"
        if ($_.Exception.Response) {
            $stream = $_.Exception.Response.GetResponseStream()
            $reader = New-Object System.IO.StreamReader($stream)
            $errorBody = $reader.ReadToEnd()
            Write-Error "Détails: $errorBody"
        }
        return $null
    }
}

function Create-GlpiTicket {
    param(
        [string]$Url,
        [string]$SessionToken,
        [string]$AppToken,
        [string]$Title,
        [string]$Description,
        [int]$RequesterId,
        [string]$Category = "Astreinte"
    )
    
    # Récupérer l'ID de la catégorie "Astreinte"
    $categories = Invoke-GlpiApi -Url $Url -SessionToken $SessionToken -AppToken $global:AppToken -Endpoint "/TicketCategory" -Method "GET"
    $categoryId = $null
    if ($categories) {
        $cat = $categories | Where-Object { $_.name -eq $Category -or $_.completename -like "*$Category*" } | Select-Object -First 1
        if ($cat) { $categoryId = $cat.id }
    }
    
    # Créer le ticket
    $ticketData = @{
        input = @{
            name = $Title
            content = $Description
            requesttypes_id = 1  # Incident par défaut
            urgency = 3  # Moyenne
            impact = 3   # Moyenne
            users_id_recipient = $RequesterId
        }
    }
    
    if ($categoryId) {
        $ticketData.input.itilcategories_id = $categoryId
    }
    
    $result = Invoke-GlpiApi -Url $Url -SessionToken $SessionToken -AppToken $global:AppToken -Endpoint "/Ticket" -Method "POST" -Body $ticketData
    return $result
}

function Show-TaskDialog {
    param(
        [hashtable]$Task,
        [int]$Index,
        [int]$Total
    )
    
    $xaml = @"
<Window xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation"
        xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"
        Title="Tâche $Index / $Total" Height="450" Width="550"
        WindowStartupLocation="CenterScreen" ResizeMode="NoResize">
    <Grid Margin="20">
        <Grid.RowDefinitions>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="Auto"/>
            <RowDefinition Height="*"/>
            <RowDefinition Height="Auto"/>
        </Grid.RowDefinitions>
        <Grid.ColumnDefinitions>
            <ColumnDefinition Width="Auto"/>
            <ColumnDefinition Width="*"/>
        </Grid.ColumnDefinitions>
        
        <TextBlock Grid.Row="0" Grid.ColumnSpan="2" Text="Tâche d'astreinte $Index / $Total" FontSize="18" FontWeight="Bold" Margin="0,0,0,20"/>
        
        <TextBlock Grid.Row="1" Grid.Column="0" Text="Date / Heure:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="1" Grid.Column="1" x:Name="txtDate" Text="{Binding Date}" VerticalAlignment="Center" Margin="0,5"/>
        
        <TextBlock Grid.Row="2" Grid.Column="0" Text="Durée:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="2" Grid.Column="1" x:Name="txtDuration" Text="{Binding Duration}" VerticalAlignment="Center" Margin="0,5"/>
        
        <TextBlock Grid.Row="3" Grid.Column="0" Text="Durée appel:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="3" Grid.Column="1" x:Name="txtCallDuration" Text="{Binding CallDuration}" VerticalAlignment="Center" Margin="0,5"/>
        
        <TextBlock Grid.Row="4" Grid.Column="0" Text="Description:" VerticalAlignment="Top" Margin="0,5" FontWeight="Bold"/>
        <TextBox Grid.Row="4" Grid.Column="1" x:Name="txtNature" Text="{Binding Nature}" TextWrapping="Wrap" VerticalScrollBarVisibility="Auto" Height="80" Margin="0,5" Padding="5" IsReadOnly="True"/>
        
        <TextBlock Grid.Row="5" Grid.Column="0" Text="Déplacement nécessaire:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="5" Grid.Column="1" x:Name="txtRelocation" Text="{Binding Relocation}" VerticalAlignment="Center" Margin="0,5"/>
        
        <TextBlock Grid.Row="6" Grid.Column="0" Text="Résolue:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="6" Grid.Column="1" x:Name="txtResolved" Text="{Binding Resolved}" VerticalAlignment="Center" Margin="0,5"/>
        
        <TextBlock Grid.Row="7" Grid.Column="0" Text="Date de fin:" VerticalAlignment="Center" Margin="0,5" FontWeight="Bold"/>
        <TextBlock Grid.Row="7" Grid.Column="1" x:Name="txtEndDate" Text="{Binding EndDate}" VerticalAlignment="Center" Margin="0,5"/>
        
        <StackPanel Grid.Row="9" Orientation="Horizontal" HorizontalAlignment="Right">
            <Button x:Name="btnIgnore" Content="Ignorer cette tâche" Width="150" Margin="5" Background="#FF6B6B" Foreground="White"/>
            <Button x:Name="btnCreate" Content="Créer le ticket GLPI" Width="150" Margin="5" Background="#4CAF50" Foreground="White"/>
        </StackPanel>
    </Grid>
</Window>
"@

    $window = [Windows.Markup.XamlReader]::Load((New-Object System.Xml.XmlNodeReader ($xaml)))
    $window.DataContext = $Task
    
    $btnIgnore = $window.FindName("btnIgnore")
    $btnCreate = $window.FindName("btnCreate")
    
    $userChoice = $null
    $btnIgnore.Add_Click({ $script:userChoice = "Ignore"; $window.Close() })
    $btnCreate.Add_Click({ $script:userChoice = "Create"; $window.Close() })
    
    $window.ShowDialog() | Out-Null
    return $userChoice
}

function Show-SummaryDialog {
    param(
        [int]$Created,
        [int]$Ignored,
        [int]$Total
    )
    
    $message = @"
Import terminé !

📊 Résumé :
• Total tâches traitées : $Total
• ✅ Tickets créés : $Created
• ⏭️ Tâches ignorées : $Ignored

L'import est terminé.
"@

    Show-MessageBox -Message $message -Title "Import terminé" -Icon 'Information'
}

#endregion

#region Script principal

Write-Host "===========================================" -ForegroundColor Cyan
Write-Host "  Astreintyzer → GLPI Import Script" -ForegroundColor Cyan
Write-Host "===========================================" -ForegroundColor Cyan
Write-Host ""

# 1. Sélection du fichier CSV
$csvPath = $null
if ($args.Count -gt 0) {
    $csvPath = $args[0]
}
else {
    Write-Host "Sélectionnez le fichier CSV d'export..." -ForegroundColor Yellow
    $csvPath = Select-CsvFile
}

if (-not $csvPath -or -not (Test-Path $csvPath)) {
    Show-MessageBox -Message "Aucun fichier CSV sélectionné. Arrêt du script." -Title "Annulé" -Icon 'Warning'
    exit 1
}

Write-Host "Fichier CSV : $csvPath" -ForegroundColor Green

# 2. Lecture du CSV
try {
    $csvContent = Get-Content -Path $csvPath -Encoding UTF8
    
    # Le CSV utilise des point-virgules comme séparateur
    $headerLine = $csvContent | Where-Object { $_ -like "Date/Heure Appel*" } | Select-Object -First 1
    if (-not $headerLine) {
        throw "Format CSV non reconnu (en-tête non trouvée)"
    }
    
    # Parser le CSV manuellement (séparateur ;)
    $dataLines = $csvContent | Where-Object { $_ -and $_ -notlike "Astreintier*" -and $_ -notlike "Email*" -and $_ -notlike "Debut Periode*" -and $_ -notlike "Fin Periode*" -and $_ -notlike "Date/Heure Appel*" -and $_ -notlike "" }
    
    $tasks = @()
    foreach ($line in $dataLines) {
        $parts = $line -split ';'
        if ($parts.Count -ge 7) {
            $tasks += @{
                DateAppel = $parts[0].Trim()
                DateFin = $parts[1].Trim()
                DureeAppelSec = [int]($parts[2].Trim())
                DureeTacheMin = [int]($parts[3].Trim())
                Nature = $parts[4].Trim()
                Deplacement = $parts[5].Trim()
                Resolu = $parts[6].Trim()
            }
        }
    }
    
    if ($tasks.Count -eq 0) {
        Show-MessageBox -Message "Aucune tâche trouvée dans le fichier CSV." -Title "Aucune donnée" -Icon 'Warning'
        exit 0
    }
    
    Write-Host "Trouvé $($tasks.Count) tâche(s) dans le CSV" -ForegroundColor Green
}
catch {
    Show-MessageBox -Message "Erreur lecture CSV : $($_.Exception.Message)" -Title "Erreur" -Icon 'Error'
    exit 1
}

# 3. Demander les identifiants GLPI
$credentials = Get-GlpiCredentials
if (-not $credentials) {
    Show-MessageBox -Message "Connexion annulée." -Title "Annulé" -Icon 'Warning'
    exit 0
}

$global:GlpiUrl = $credentials.Url.TrimEnd('/')
$global:UserToken = $credentials.UserToken
$global:AppToken = $credentials.AppToken

Write-Host "Test de connexion à GLPI..." -ForegroundColor Yellow
$connResult = Test-GlpiConnection -Url $global:GlpiUrl -UserToken $global:UserToken -AppToken $global:AppToken

if (-not $connResult.Success) {
    Show-MessageBox -Message "Échec de la connexion à GLPI :`n$($connResult.Error)" -Title "Erreur de connexion" -Icon 'Error'
    exit 1
}

$sessionToken = $connResult.SessionToken
$userInfo = $connResult.User
Write-Host "Connexion OK ! Session: $sessionToken" -ForegroundColor Green

# Récupérer l'ID de l'utilisateur connecté
$requesterId = $userInfo.id ?? $userInfo.users_id ?? 1

# 4. Traiter chaque tâche
$createdCount = 0
$ignoredCount = 0

for ($i = 0; $i -lt $tasks.Count; $i++) {
    $task = $tasks[$i]
    
    # Construire l'objet pour l'affichage
    $displayTask = @{
        Date = $task.DateAppel
        Duration = "$($task.DureeTacheMin) min"
        CallDuration = "$($task.DureeAppelSec) sec"
        Nature = $task.Nature
        Relocation = if ($task.Deplacement -eq "Oui") "Oui" else "Non"
        Resolved = if ($task.Resolu -eq "Oui") "Oui" else "Non"
        EndDate = $task.DateFin
    }
    
    $choice = Show-TaskDialog -Task $displayTask -Index ($i + 1) -Total $tasks.Count
    
    if ($choice -eq "Create") {
        # Créer le ticket GLPI
        $title = "Astreinte - $($task.DateAppel) - $($userInfo.name ?? $userInfo.realname ?? "Agent")"
        
        $description = @"
Date/Heure début : $($task.DateAppel)
Durée de la tâche : $($task.DureeTacheMin) minutes
Durée de l'appel : $($task.DureeAppelSec) secondes
Date de fin : $($task.DateFin)

Description : $($task.Nature)

Déplacement nécessaire : $($task.Deplacement)
Tâche résolue : $($task.Resolu)
"@
        
        $result = Create-GlpiTicket -Url $global:GlpiUrl -SessionToken $sessionToken -AppToken $global:AppToken -Title $title -Description $description -RequesterId $requesterId
        
        if ($result -and $result.id) {
            $createdCount++
            Write-Host "✅ Ticket #$($result.id) créé : $title" -ForegroundColor Green
        }
        else {
            Show-MessageBox -Message "Erreur lors de la création du ticket pour : $($task.DateAppel)" -Title "Erreur" -Icon 'Error'
            $ignoredCount++
        }
    }
    else {
        $ignoredCount++
        Write-Host "⏭️ Tâche ignorée : $($task.DateAppel)" -ForegroundColor Yellow
    }
}

# Fermer la session GLPI
try {
    Invoke-RestMethod -Uri "$global:GlpiUrl/killSession" -Method GET -Headers @{
        "Session-Token" = $sessionToken
        "App-Token" = $global:AppToken
    } -TimeoutSec 5 | Out-Null
}
catch {}

# 5. Afficher le résumé
Show-SummaryDialog -Created $createdCount -Ignored $ignoredCount -Total $tasks.Count

Write-Host "`nImport terminé !" -ForegroundColor Cyan
Write-Host "Tickets créés : $createdCount" -ForegroundColor Green
Write-Host "Tâches ignorées : $ignoredCount" -ForegroundColor Yellow

#endregion

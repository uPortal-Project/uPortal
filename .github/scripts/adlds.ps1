# Installs Microsoft's AD LDS (the LDAP part of Active Directory, without a domain) on a Windows
# runner and creates an empty instance for the AdLdsTest classes. The account of the tests gets a
# random password. Its address and its account go to the next steps in the ADLDS_* variables.
$ErrorActionPreference = 'Stop'
# Windows can reserve blocks of ports from 49152 up, and the setup then says that its port is in use
$port = 1389
$base = 'DC=example,DC=edu'

Install-WindowsFeature ADLDS | Format-Table Success, RestartNeeded

New-Item -ItemType Directory -Force C:\adlds | Out-Null
@"
[ADAMInstall]
InstallType=Unique
InstanceName=uportal
LocalLDAPPortToListenOn=$port
LocalSSLPortToListenOn=1636
NewApplicationPartitionToCreate="$base"
DataFilesPath=C:\adlds\data
LogFilesPath=C:\adlds\data
ImportLDIFFiles="MS-User.LDF" "MS-InetOrgPerson.LDF"
"@ | Set-Content -Encoding Ascii C:\adlds\answer.txt
$install = Start-Process "$env:windir\ADAM\adaminstall.exe" -ArgumentList '/answer:C:\adlds\answer.txt' -PassThru
if (-not $install.WaitForExit(300000)) { throw 'adaminstall.exe did not end in 5 minutes' }
if ($install.ExitCode -ne 0) {
    Get-Content "$env:windir\debug\adamsetup.log" -Tail 60
    throw "adaminstall.exe ended with $($install.ExitCode)"
}

# The tests sign in with a name and a password and without TLS. Windows Server 2025 refuses that, even
# with this setting, so the workflow uses Windows Server 2022.
Set-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Services\ADAM_uportal\Parameters' LDAPServerIntegrity 1 -Type DWord
Restart-Service ADAM_uportal -Force

Add-Type -AssemblyName System.DirectoryServices.Protocols
$server = New-Object System.DirectoryServices.Protocols.LdapDirectoryIdentifier('localhost', $port)
$directory = New-Object System.DirectoryServices.Protocols.LdapConnection($server)
$directory.AuthType = 'Negotiate' # as the user of the runner, who made the instance
$directory.SessionOptions.ProtocolVersion = 3
# A password can only be set over an encrypted connection
$directory.SessionOptions.Signing = $true
$directory.SessionOptions.Sealing = $true
$directory.Bind()

function Set-Attribute($dn, $name, $value, $operation = 'Replace') {
    # The comma keeps the bytes of a password together as one value
    $change = [System.DirectoryServices.Protocols.ModifyRequest]::new(
        $dn, [System.DirectoryServices.Protocols.DirectoryAttributeOperation]$operation, $name, [object[]](, $value))
    $directory.SendRequest($change) | Out-Null
}

$bytes = New-Object byte[] 24
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$password = 'aA1!' + [Convert]::ToBase64String($bytes)
Write-Output "::add-mask::$password"
$user = "CN=portal,$base"
$directory.SendRequest((New-Object System.DirectoryServices.Protocols.AddRequest($user, 'user'))) | Out-Null
Set-Attribute $user 'unicodePwd' ([System.Text.Encoding]::Unicode.GetBytes("`"$password`""))
Set-Attribute $user 'msDS-UserAccountDisabled' 'FALSE'
# The tests create their own entries
Set-Attribute "CN=Administrators,CN=Roles,$base" 'member' $user 'Add'

@("ADLDS_URL=ldap://localhost:$port", "ADLDS_USER=$user", "ADLDS_PASSWORD=$password") |
    Out-File -Append -Encoding utf8 $env:GITHUB_ENV

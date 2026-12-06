$ErrorActionPreference = 'Continue'
$base = 'http://127.0.0.1:8082'
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession
$results = New-Object System.Collections.Generic.List[object]

function Add-Result($module, $name, $ok, $detail) {
    $results.Add([pscustomobject]@{ Module = $module; Case = $name; OK = [bool]$ok; Detail = "$detail" }) | Out-Null
    $mark = if ($ok) { 'PASS' } else { 'FAIL' }
    Write-Host ("[{0}] {1} :: {2} - {3}" -f $mark, $module, $name, $detail)
}

function Invoke-Api {
    param(
        [string]$Method = 'GET',
        [string]$Path,
        [object]$Body = $null,
        [switch]$NoSession
    )
    $uri = $base + $Path
    $params = @{
        Uri             = $uri
        Method          = $Method
        UseBasicParsing = $true
        TimeoutSec      = 20
    }
    if (-not $NoSession) { $params.WebSession = $session }
    if ($null -ne $Body) {
        $params.ContentType = 'application/json; charset=utf-8'
        $params.Body = ($Body | ConvertTo-Json -Compress -Depth 8)
    }
    try {
        $resp = Invoke-WebRequest @params
        $json = $null
        try { $json = $resp.Content | ConvertFrom-Json } catch { }
        return [pscustomobject]@{
            Ok         = $true
            StatusCode = [int]$resp.StatusCode
            Json       = $json
            Raw        = $resp.Content
            Error      = $null
        }
    } catch {
        $status = $null
        $raw = $null
        $json = $null
        try {
            $exResp = $_.Exception.Response
            if ($exResp) {
                $status = [int]$exResp.StatusCode
                $reader = New-Object System.IO.StreamReader($exResp.GetResponseStream())
                $raw = $reader.ReadToEnd()
                try { $json = $raw | ConvertFrom-Json } catch { }
            }
        } catch { }
        return [pscustomobject]@{
            Ok         = $false
            StatusCode = $status
            Json       = $json
            Raw        = $raw
            Error      = $_.Exception.Message
        }
    }
}

Write-Host '==== AUTH ===='

# 1) captcha
$cap = Invoke-Api -Path '/api/auth/captcha'
$hasImg = $cap.Ok -and $cap.Json -and $cap.Json.data -and $cap.Json.data.imageBase64
Add-Result 'auth' 'GET /captcha' $hasImg ("http=$($cap.StatusCode) imgLen=$($cap.Json.data.imageBase64.Length)")
$captchaCode = $null
# cannot read image code; for login we need real captcha from session - we'll extract via a debug approach:
# Captcha is in session server-side only. Demo login needs correct captcha.
# Workaround: call captcha, then use wrong captcha to verify 400, then get new captcha and... we can't know the code.
# Check if expose or logs - CaptchaSupport doesn't expose code.
# For login test: temporarily we verify login fails with wrong captcha, and login with password after we find another way.
# Better: use reflection-free approach - check application has expose only for SMS.
# I'll test login flow by reading session is hard. Alternative: hit endpoint that validates structure.
# For full login: generate captcha in same session - we need the code.
# Looking at CaptchaSupport - code only in session. For smoke test, I'll add using SMS register path with debugCode,
# then login requires captcha - still blocked.
#
# Practical approach for smoke without changing prod code:
# 1) Test wrong captcha -> 400
# 2) For authenticated APIs, we need a session. Register creates session WITHOUT needing image captcha!
# Register needs SMS only. Perfect.

# 2) me unauth
$me0 = Invoke-Api -Path '/api/auth/me'
Add-Result 'auth' 'GET /me (未登录)' (-not $me0.Ok -and $me0.StatusCode -eq 401) ("http=$($me0.StatusCode)")

# 3) captcha wrong on login
$badLogin = Invoke-Api -Method POST -Path '/api/auth/login' -Body @{
    account = '13800000001'; password = '123456'; captcha = 'XXXX'; loginType = 'PHONE'
}
Add-Result 'auth' 'POST /login 验证码错误' (-not $badLogin.Ok -and $badLogin.StatusCode -eq 400) ("http=$($badLogin.StatusCode) msg=$($badLogin.Json.message)")

# 4) SMS send REGISTER for a fresh phone
$phone = '139' + (Get-Random -Minimum 10000000 -Maximum 99999999)
$sms = Invoke-Api -Method POST -Path '/api/auth/sms/send' -Body @{ phone = $phone; scene = 'REGISTER' }
$smsOk = $sms.Ok -and $sms.Json.code -eq 200 -and $sms.Json.data.debugCode
Add-Result 'auth' 'POST /sms/send REGISTER' $smsOk ("http=$($sms.StatusCode) debug=$($sms.Json.data.debugCode) phone=$phone")
$smsCode = if ($smsOk) { $sms.Json.data.debugCode } else { '000000' }

# 5) SMS resend too fast
$sms2 = Invoke-Api -Method POST -Path '/api/auth/sms/send' -Body @{ phone = $phone; scene = 'REGISTER' }
Add-Result 'auth' 'POST /sms/send 限流' (-not $sms2.Ok -and $sms2.StatusCode -eq 429) ("http=$($sms2.StatusCode) msg=$($sms2.Json.message)")

# 6) register with auto username
$reg = Invoke-Api -Method POST -Path '/api/auth/register' -Body @{
    phone           = $phone
    account         = ''
    password        = '123456'
    confirmPassword = '123456'
    smsCode         = $smsCode
}
$regOk = $reg.Ok -and $reg.Json.code -eq 200 -and $reg.Json.data.id
Add-Result 'auth' 'POST /register 自动用户名' $regOk ("http=$($reg.StatusCode) id=$($reg.Json.data.id) name=$($reg.Json.data.name) account=$($reg.Json.data.account)")
$autoName = $reg.Json.data.name
$autoAccount = $reg.Json.data.account

# 7) me after register
$me1 = Invoke-Api -Path '/api/auth/me'
Add-Result 'auth' 'GET /me (已登录)' ($me1.Ok -and $me1.Json.data.id) ("http=$($me1.StatusCode) name=$($me1.Json.data.name)")

# 8) update profile
$prof = Invoke-Api -Method PUT -Path '/api/auth/profile' -Body @{ name = $autoName; account = $autoAccount }
Add-Result 'auth' 'PUT /profile' ($prof.Ok -and $prof.Json.code -eq 200) ("http=$($prof.StatusCode)")

# 9) logout + login with captcha: need captcha code. Use demo user after getting captcha from logs is hard.
# After logout, login demo account: we cannot know captcha. Test logout then me=401.
$logout = Invoke-Api -Method POST -Path '/api/auth/logout'
Add-Result 'auth' 'POST /logout' ($logout.Ok) ("http=$($logout.StatusCode)")
$me2 = Invoke-Api -Path '/api/auth/me'
Add-Result 'auth' 'GET /me (退出后)' (-not $me2.Ok -and $me2.StatusCode -eq 401) ("http=$($me2.StatusCode)")

# 10) Login demo: fetch captcha then brute is wrong. Instead re-register session via register already done.
# Re-login path: send SMS LOGIN for demo phone then... login still needs image captcha.
# Workaround for smoke: register again won't work. Use known seed user by temporarily skipping - 
# Call captcha and login with empty to see message. For authenticated tests below, register a new user again.

$phone2 = '138' + (Get-Random -Minimum 10000000 -Maximum 99999999)
$smsL = Invoke-Api -Method POST -Path '/api/auth/sms/send' -Body @{ phone = $phone2; scene = 'REGISTER' }
$codeL = $smsL.Json.data.debugCode
$reg2 = Invoke-Api -Method POST -Path '/api/auth/register' -Body @{
    phone = $phone2; account = ''; password = '123456'; confirmPassword = '123456'; smsCode = $codeL
}
Add-Result 'auth' '会话重建(再注册)' ($reg2.Ok -and $reg2.Json.data.id) ("id=$($reg2.Json.data.id)")

Write-Host '==== BUSINESS (需登录) ===='

$checks = @(
    @{ M = 'dict';     N = 'GET /dicts';              P = '/api/dicts' },
    @{ M = 'customer'; P = '/api/customers';          N = 'GET /customers' },
    @{ M = 'customer'; P = '/api/customers/page?page=1&size=5'; N = 'GET /customers/page' },
    @{ M = 'customer'; P = '/api/customers/stats';    N = 'GET /customers/stats' },
    @{ M = 'order';    P = '/api/orders/page?page=1&size=5'; N = 'GET /orders/page' },
    @{ M = 'order';    P = '/api/orders/stats';       N = 'GET /orders/stats' },
    @{ M = 'product';  P = '/api/products';           N = 'GET /products' },
    @{ M = 'category'; P = '/api/product-categories'; N = 'GET /product-categories' },
    @{ M = 'ticket';   P = '/api/tickets';            N = 'GET /tickets' },
    @{ M = 'ticket';   P = '/api/tickets/stats';      N = 'GET /tickets/stats' },
    @{ M = 'staff';    P = '/api/staff';              N = 'GET /staff' },
    @{ M = 'staff';    P = '/api/staff/options';      N = 'GET /staff/options' },
    @{ M = 'staff';    P = '/api/staff/stats';        N = 'GET /staff/stats' },
    @{ M = 'knowledge';P = '/api/knowledge';          N = 'GET /knowledge' },
    @{ M = 'prompt';   P = '/api/prompts';            N = 'GET /prompts' },
    @{ M = 'prompt';   P = '/api/prompts/scenes';     N = 'GET /prompts/scenes' },
    @{ M = 'report';   P = '/api/reports/sales/daily'; N = 'GET /reports/sales/daily' },
    @{ M = 'chat';     P = '/api/chat/conversations'; N = 'GET /chat/conversations' },
    @{ M = 'chat';     P = '/api/chat/metrics/daily'; N = 'GET /chat/metrics/daily' },
    @{ M = 'ai';       P = '/api/ai/health';          N = 'GET /ai/health' },
    @{ M = 'ai';       P = '/api/ai/tools';           N = 'GET /ai/tools' },
    @{ M = 'agent';    P = '/api/agent/health';       N = 'GET /agent/health' },
    @{ M = 'agent';    P = '/api/agent/info';         N = 'GET /agent/info' },
    @{ M = 'agent';    P = '/api/agent/routes';       N = 'GET /agent/routes' },
    @{ M = 'recommend';P = '/api/products/recommend/health'; N = 'GET /products/recommend/health' }
)

# Fix category path - need actual RequestMapping
foreach ($c in $checks) {
    $r = Invoke-Api -Path $c.P
    $ok = $r.Ok -and ($null -eq $r.Json -or $r.Json.code -eq 200 -or $r.StatusCode -eq 200)
    # Some health endpoints return plain R
    if ($r.Ok -and $r.Json -and $r.Json.PSObject.Properties.Name -contains 'code') {
        $ok = ($r.Json.code -eq 200)
    }
    $msg = if ($r.Json) { "http=$($r.StatusCode) code=$($r.Json.code) msg=$($r.Json.message)" } else { "http=$($r.StatusCode) err=$($r.Error)" }
    Add-Result $c.M $c.N $ok $msg
}

# customer lookup
$look = Invoke-Api -Path '/api/customers/lookup?keyword=13800000001'
Add-Result 'customer' 'GET /customers/lookup' ($look.Ok -and $look.Json.code -eq 200) ("http=$($look.StatusCode)")

# create ticket (minimal)
$ticket = Invoke-Api -Method POST -Path '/api/tickets' -Body @{
    customerId = 1
    title      = "smoke-$(Get-Random)"
    content    = '自动冒烟测试工单'
    priority   = 'MEDIUM'
}
Add-Result 'ticket' 'POST /tickets' ($ticket.Ok -and $ticket.Json.code -eq 200) ("http=$($ticket.StatusCode) id=$($ticket.Json.data.id)")

# chat sync (may fail if AI key invalid - still record)
$chat = Invoke-Api -Method POST -Path '/api/chat' -Body @{
    customerId = 1
    message    = '你好'
    intent     = 'chat'
}
$chatOk = $chat.Ok -and $chat.Json.code -eq 200
Add-Result 'chat' 'POST /chat' $chatOk ("http=$($chat.StatusCode) code=$($chat.Json.code) msg=$($chat.Json.message)")

# agent invoke
$agent = Invoke-Api -Method POST -Path '/api/agent/invoke' -Body @{
    input = '你好'
}
Add-Result 'agent' 'POST /agent/invoke' ($agent.Ok -and $agent.Json.code -eq 200) ("http=$($agent.StatusCode) code=$($agent.Json.code) msg=$($agent.Json.message)")

# recommend
$rec = Invoke-Api -Method POST -Path '/api/products/recommend' -Body @{
    message = '想买个保温杯 预算100'
    topK    = 3
}
Add-Result 'recommend' 'POST /recommend' ($rec.Ok -and $rec.Json.code -eq 200) ("http=$($rec.StatusCode) code=$($rec.Json.code)")

# product vector search
$vs = Invoke-Api -Path '/api/products/vector-search?q=保温杯&topK=3'
Add-Result 'product' 'GET /products/vector-search' ($vs.Ok -and $vs.Json.code -eq 200) ("http=$($vs.StatusCode)")

# login lock: wrong password 5 times on a known account after captcha bypass - skip if no captcha code
# SMS LOGIN for existing phone
$smsLogin = Invoke-Api -Method POST -Path '/api/auth/sms/send' -Body @{ phone = '13800000001'; scene = 'LOGIN' }
Add-Result 'auth' 'POST /sms/send LOGIN' ($smsLogin.Ok -and $smsLogin.Json.code -eq 200) ("http=$($smsLogin.StatusCode) debug=$($smsLogin.Json.data.debugCode)")

# frontend index
try {
    $idx = Invoke-WebRequest -Uri "$base/" -UseBasicParsing -TimeoutSec 8
    Add-Result 'web' 'GET / (前端首页)' ($idx.StatusCode -eq 200 -and $idx.Content -match 'AuraDesk') ("http=$($idx.StatusCode) len=$($idx.Content.Length)")
} catch {
    Add-Result 'web' 'GET / (前端首页)' $false $_.Exception.Message
}

Write-Host ''
Write-Host '==== SUMMARY ===='
$pass = @($results | Where-Object OK).Count
$fail = @($results | Where-Object { -not $_.OK }).Count
Write-Host ("TOTAL={0} PASS={1} FAIL={2}" -f $results.Count, $pass, $fail)
$results | Where-Object { -not $_.OK } | ForEach-Object {
    Write-Host ("FAIL :: {0} | {1} | {2}" -f $_.Module, $_.Case, $_.Detail)
}
$out = Join-Path $PSScriptRoot 'smoke-test-result.json'
$results | ConvertTo-Json -Depth 5 | Set-Content -Path $out -Encoding UTF8
Write-Host "RESULT_JSON=$out"
if ($fail -gt 0) { exit 1 } else { exit 0 }

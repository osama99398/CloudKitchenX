$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location $repoRoot

function Write-Step($message) {
    Write-Host "==> $message" -ForegroundColor Cyan
}

function Invoke-JsonRequest {
    param(
        [Parameter(Mandatory = $true)][string]$Method,
        [Parameter(Mandatory = $true)][string]$Uri,
        [hashtable]$Headers,
        $Body,
        [int]$TimeoutSec = 60
    )

    $invokeParams = @{
        Method      = $Method
        Uri         = $Uri
        TimeoutSec  = $TimeoutSec
        ContentType = 'application/json'
    }

    if ($Headers) {
        $invokeParams.Headers = $Headers
    }

    if ($null -ne $Body) {
        $invokeParams.Body = ($Body | ConvertTo-Json -Depth 10)
    }

    return Invoke-RestMethod @invokeParams
}

function Wait-HttpOk {
    param(
        [Parameter(Mandatory = $true)][string]$Uri,
        [int]$TimeoutSeconds = 180
    )

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $response = Invoke-WebRequest -Uri $Uri -UseBasicParsing -TimeoutSec 10
            if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 300) {
                return
            }
        } catch {
        }
        Start-Sleep -Seconds 3
    }

    throw "Timed out waiting for $Uri"
}

function Wait-OrderTerminalState {
    param(
        [Parameter(Mandatory = $true)][string]$OrderId,
        [Parameter(Mandatory = $true)][string]$Token,
        [Parameter(Mandatory = $true)][string[]]$ExpectedStatuses,
        [int]$TimeoutSeconds = 120
    )

    $headers = @{ Authorization = "Bearer $Token" }
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $orderResponse = Invoke-JsonRequest -Method GET -Uri "http://localhost:8080/api/v1/orders/$OrderId" -Headers $headers
        $status = $orderResponse.data.status
        if ($ExpectedStatuses -contains $status) {
            return $orderResponse
        }
        Start-Sleep -Seconds 2
    }

    throw "Timed out waiting for order $OrderId to reach one of: $($ExpectedStatuses -join ', ')"
}

Write-Step 'Packaging extracted services for Docker runtime images'
.\mvnw.cmd -DskipTests package | Out-Null

Write-Step 'Starting extracted-service local stack'
docker compose up -d postgres redis localstack identity-service user-service restaurant-service order-service payment-service api-gateway | Out-Null

Write-Step 'Waiting for gateway and core services to become healthy'
Wait-HttpOk -Uri 'http://localhost:8080/actuator/health'
Wait-HttpOk -Uri 'http://localhost:8083/actuator/health'
Wait-HttpOk -Uri 'http://localhost:8084/actuator/health'
Wait-HttpOk -Uri 'http://localhost:8085/actuator/health'

$ownerEmail = "owner-$([guid]::NewGuid().ToString('N').Substring(0, 12))@cloudkitchenx.dev"
$customerEmail = "customer-$([guid]::NewGuid().ToString('N').Substring(0, 12))@cloudkitchenx.dev"
$password = 'Phase14Cutover!123'

Write-Step 'Registering owner and customer through the gateway'
$ownerAuth = Invoke-JsonRequest -Method POST -Uri 'http://localhost:8080/api/v1/auth/register' -Body @{
    email = $ownerEmail
    password = $password
    fullName = 'Phase 14 Owner'
    role = 'RESTAURANT_ADMIN'
}
$customerAuth = Invoke-JsonRequest -Method POST -Uri 'http://localhost:8080/api/v1/auth/register' -Body @{
    email = $customerEmail
    password = $password
    fullName = 'Phase 14 Customer'
    role = 'CUSTOMER'
}

$ownerToken = $ownerAuth.data.accessToken
$customerToken = $customerAuth.data.accessToken
$ownerUserId = $ownerAuth.data.userId
$customerUserId = $customerAuth.data.userId

Write-Step 'Creating restaurant, menu item, and inventory through extracted restaurant-service via gateway'
$ownerHeaders = @{ Authorization = "Bearer $ownerToken" }
$restaurant = Invoke-JsonRequest -Method POST -Uri 'http://localhost:8080/api/v1/restaurants' -Headers $ownerHeaders -Body @{
    ownerUserId = $ownerUserId
    name = 'Phase 14 Cutover Kitchen'
    cuisine = 'Mediterranean'
}
$restaurantId = $restaurant.data.restaurantId

$menuItem = Invoke-JsonRequest -Method POST -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/menu-items" -Headers $ownerHeaders -Body @{
    name = 'Cutover Bowl'
    description = 'Bowl used for extracted saga verification'
    price = 18.75
    available = $true
}
$menuItemId = $menuItem.data.menuItems[0].menuItemId

$inventory = Invoke-JsonRequest -Method POST -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/inventory-items" -Headers $ownerHeaders -Body @{
    menuItemId = $menuItemId
    itemName = 'Cutover Bowl'
    availableQuantity = 5
    reorderThreshold = 1
}
$inventoryItemId = $inventory.data.inventoryItemId

Write-Step 'Placing a successful order through gateway -> order-service'
$idempotencyKey1 = "phase14-cutover-success-$([guid]::NewGuid().ToString('N'))"
$customerHeaders = @{ Authorization = "Bearer $customerToken"; 'Idempotency-Key' = $idempotencyKey1 }
$orderSuccess = Invoke-JsonRequest -Method POST -Uri 'http://localhost:8080/api/v1/orders' -Headers $customerHeaders -Body @{
    customerUserId = $customerUserId
    restaurantId = $restaurantId
    paymentSimulationMode = 'SUCCESS'
    orderLines = @(@{ menuItemId = $menuItemId; quantity = 1 })
}
$successOrderId = $orderSuccess.data.orderId
$successOrder = Wait-OrderTerminalState -OrderId $successOrderId -Token $customerToken -ExpectedStatuses @('RESTAURANT_CONFIRMED')
$successPayment = Invoke-JsonRequest -Method GET -Uri "http://localhost:8080/api/v1/payments/orders/$successOrderId" -Headers @{ Authorization = "Bearer $customerToken" }

Write-Step 'Forcing inventory failure to validate payment refund compensation'
Invoke-JsonRequest -Method POST -Uri "http://localhost:8080/api/v1/restaurants/$restaurantId/inventory-items/$inventoryItemId/adjustments" -Headers $ownerHeaders -Body @{
    quantityDelta = -5
} | Out-Null

$idempotencyKey2 = "phase14-cutover-compensation-$([guid]::NewGuid().ToString('N'))"
$customerHeaders2 = @{ Authorization = "Bearer $customerToken"; 'Idempotency-Key' = $idempotencyKey2 }
$orderCompensation = Invoke-JsonRequest -Method POST -Uri 'http://localhost:8080/api/v1/orders' -Headers $customerHeaders2 -Body @{
    customerUserId = $customerUserId
    restaurantId = $restaurantId
    paymentSimulationMode = 'SUCCESS'
    orderLines = @(@{ menuItemId = $menuItemId; quantity = 1 })
}
$compOrderId = $orderCompensation.data.orderId
$compOrder = Wait-OrderTerminalState -OrderId $compOrderId -Token $customerToken -ExpectedStatuses @('CANCELLED')
$compPayment = Invoke-JsonRequest -Method GET -Uri "http://localhost:8080/api/v1/payments/orders/$compOrderId" -Headers @{ Authorization = "Bearer $customerToken" }
$timeline = Invoke-JsonRequest -Method GET -Uri "http://localhost:8080/api/v1/orders/$compOrderId/timeline" -Headers @{ Authorization = "Bearer $customerToken" }

$timelineTypes = @($timeline.data | ForEach-Object { $_.eventType })
if ($successPayment.data.status -ne 'AUTHORIZED') {
    throw "Expected successful order payment to be AUTHORIZED but got $($successPayment.data.status)"
}
if ($compPayment.data.status -ne 'REFUNDED') {
    throw "Expected compensated order payment to be REFUNDED but got $($compPayment.data.status)"
}
if (-not ($timelineTypes -contains 'INVENTORY_RESERVATION_FAILED')) {
    throw 'Expected INVENTORY_RESERVATION_FAILED in compensated order timeline'
}
if (-not ($timelineTypes -contains 'PAYMENT_REFUNDED')) {
    throw 'Expected PAYMENT_REFUNDED in compensated order timeline'
}
if (-not ($timelineTypes -contains 'ORDER_CANCELLED')) {
    throw 'Expected ORDER_CANCELLED in compensated order timeline'
}

Write-Step 'Extracted saga verification completed successfully'
[pscustomobject]@{
    successOrderId = $successOrderId
    successOrderStatus = $successOrder.data.status
    successPaymentStatus = $successPayment.data.status
    compensatedOrderId = $compOrderId
    compensatedOrderStatus = $compOrder.data.status
    compensatedPaymentStatus = $compPayment.data.status
    compensatedTimeline = ($timelineTypes -join ',')
} | ConvertTo-Json -Depth 4


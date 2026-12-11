# Implementation Plan - Order Replacement Feature & Supabase Table

Add a product replacement feature in `OrderDetailsActivity` that appears when an order is delivered. Clicking "Replace Product" opens a selection dialog showing all products in the order (`order_items`), allowing the user to select items and specify a reason. Submitting inserts the replacement record into a new `replace` table in Supabase.

## User Review Required

> [!IMPORTANT]
> - We will use the existing `btnReplaceProduct` button in `OrderDetailsActivity` which currently appears only when order status is "Delivered".
> - We will create a custom selection dialog in `OrderDetailsActivity` listing the ordered items (`order_items`), checkboxes/selection for items, and a reason selector (or input).
> - When submitted, we will insert records into a Supabase table named `replace`.
> - We will provide the SQL script to create the `replace` table in Supabase.

## Proposed Changes

### [Order Details & Supabase Integration]

#### [MODIFY] [OrderDetailsActivity.java](file:///C:/Users/PRABALMISHRA/AndroidStudioProjects/lightshoppingapp/app/src/main/java/com/amstudio/lightbasket/OrderDetailsActivity.java)
- Enhance `showReplacementReasonDialog()` to display a custom dialog showing all products from `order_items` of the current order.
- Allow the user to select one or more products to replace and provide/choose a replacement reason.
- On confirming replacement, send a POST request to Supabase `replace` table using `SupabaseClient.getApiService().addData("replace", ...)`.
- Payload to insert into `replace` table:
  - `order_id` (String / UUID)
  - `order_number` (String)
  - `user_id` (String, if available from session or order data)
  - `product_id` (String)
  - `product_name` (String)
  - `product_image` (String)
  - `quantity` (Int)
  - `product_size` (String)
  - `reason` (String)
  - `status` (String, e.g., "Requested")
  - `created_at` (Timestamp / ISO string)

## Verification Plan

### Automated Tests
- Build the project using Gradle build to ensure no compilation errors.

### Manual Verification
- Deploy the app to a connected device/emulator.
- Open Order Details for a delivered order.
- Tap "Replace Product".
- Verify that the dialog displays the ordered products and reason options.
- Select product(s), pick a reason, and submit.
- Verify successful toast message and check Supabase `replace` table.

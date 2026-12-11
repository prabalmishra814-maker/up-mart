# Walkthrough - Order Replacement Feature & Supabase Integration

Implemented the order product replacement feature in `OrderDetailsActivity`, which appears when an order is delivered. Tapping "Replace Product" opens a selection dialog displaying all ordered items (`order_items`) with checkboxes, a reason selector, and additional detail input. Submitting inserts the replacement record into the new `replace` table in Supabase and updates the order status.

## Changes

### [Order Details & Replacement Feature]

#### [MODIFY] [OrderDetailsActivity.java](file:///C:/Users/PRABAL%20MISHRA/AndroidStudioProjects/lightshoppingapp/app/src/main/java/com/amstudio/lightbasket/OrderDetailsActivity.java)
- Added `currentOrderItems` list tracking all items in the order.
- Updated `showReplacementReasonDialog()` to inflate `dialog_replace_product.xml` with `ReplaceProductsAdapter` and reason selector.
- Implemented `submitReplacementToSupabase()` to send selected product rows along with reason to the Supabase `replace` table.

#### [NEW] [ReplaceProductsAdapter.java](file:///C:/Users/PRABAL%20MISHRA/AndroidStudioProjects/lightshoppingapp/app/src/main/java/com/amstudio/lightbasket/ReplaceProductsAdapter.java)
- RecyclerView adapter for listing order items with checkboxes in the replacement dialog.

#### [NEW] [dialog_replace_product.xml](file:///C:/Users/PRABAL%20MISHRA/AndroidStudioProjects/lightshoppingapp/app/src/main/res/layout/dialog_replace_product.xml)
- Dialog layout containing RecyclerView of ordered products, reason spinner, additional notes input, and submit button.

#### [NEW] [item_replace_product.xml](file:///C:/Users/PRABAL%20MISHRA/AndroidStudioProjects/lightshoppingapp/app/src/main/res/layout/item_replace_product.xml)
- Item layout for individual products in the replacement dialog list.

---

## Supabase SQL Schema (`replace` table)

Run the following SQL in your Supabase SQL Editor to create the `replace` table:

```sql
CREATE TABLE public.replace (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id TEXT NOT NULL,
    order_number TEXT,
    user_id TEXT,
    product_id TEXT,
    product_name TEXT NOT NULL,
    product_image TEXT,
    quantity INTEGER DEFAULT 1,
    product_size TEXT,
    reason TEXT NOT NULL,
    status TEXT DEFAULT 'Requested',
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

-- Optional: Enable Row Level Security (RLS) and policies if required
ALTER TABLE public.replace ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Enable read/write for authenticated users" ON public.replace
    FOR ALL USING (true) WITH CHECK (true);
```

## Verification Results

### Automated Tests
- Gradle build (`app:assembleDebug`) completed successfully with zero errors.

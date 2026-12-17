-- ============================================================
-- UP Mart - Complete Supabase PostgreSQL Schema & Test Seed
-- Run this script in: Supabase Dashboard -> SQL Editor -> New query
-- ============================================================

-- 1. Category Table
CREATE TABLE IF NOT EXISTS public."Category" (
    id BIGSERIAL PRIMARY KEY,
    category_name TEXT NOT NULL,
    category_image TEXT DEFAULT '',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 2. SubCategory Table
CREATE TABLE IF NOT EXISTS public."SubCategory" (
    id BIGSERIAL PRIMARY KEY,
    category_id BIGINT REFERENCES public."Category"(id) ON DELETE CASCADE,
    sub_category_name TEXT NOT NULL,
    sub_category_image TEXT DEFAULT '',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 3. Product Table
CREATE TABLE IF NOT EXISTS public."Product" (
    "PRODUCT_ID" TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    product_name TEXT NOT NULL,
    product_image TEXT DEFAULT '',
    product_short_description TEXT DEFAULT '',
    product_category TEXT DEFAULT '',
    product_price TEXT DEFAULT '0',
    product_main_price TEXT DEFAULT '0',
    product_mrp TEXT DEFAULT '',
    product_selling_price TEXT DEFAULT '',
    product_size TEXT DEFAULT '',
    product_description TEXT DEFAULT '',
    product_sub_category TEXT DEFAULT '',
    product_stock TEXT DEFAULT '10',
    product_brand TEXT DEFAULT '',
    product_image2 TEXT,
    product_image3 TEXT,
    product_image4 TEXT,
    product_image5 TEXT,
    product_rating TEXT DEFAULT '4.5',
    product_reviews_count TEXT DEFAULT '0',
    product_sold_count TEXT DEFAULT '0',
    manufacture_date TEXT DEFAULT '',
    expiry_date TEXT DEFAULT '',
    is_delivery_charge_applicable BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 4. Users Table
CREATE TABLE IF NOT EXISTS public."Users" (
    uid TEXT PRIMARY KEY,
    name TEXT DEFAULT '',
    profile_url TEXT DEFAULT '',
    address JSONB,
    number TEXT DEFAULT '',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 5. Cart Table
CREATE TABLE IF NOT EXISTS public.cart (
    id BIGSERIAL PRIMARY KEY,
    user_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    product_name TEXT DEFAULT '',
    product_price TEXT DEFAULT '0',
    product_mrp TEXT DEFAULT '0',
    product_image TEXT DEFAULT '',
    product_size TEXT DEFAULT '',
    quantity INT DEFAULT 1,
    is_delivery_charge_applicable BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (user_id, product_id)
);

-- 6. Wishlist Table
CREATE TABLE IF NOT EXISTS public.wishlist (
    id BIGSERIAL PRIMARY KEY,
    user_id TEXT NOT NULL,
    product_id TEXT NOT NULL,
    product_name TEXT DEFAULT '',
    product_price TEXT DEFAULT '0',
    product_image TEXT DEFAULT '',
    created_at TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (user_id, product_id)
);

-- 7. Orders Table
CREATE TABLE IF NOT EXISTS public.orders (
    id BIGSERIAL PRIMARY KEY,
    order_number TEXT NOT NULL,
    user_id TEXT NOT NULL,
    customer_name TEXT DEFAULT '',
    customer_email TEXT DEFAULT '',
    customer_phone TEXT DEFAULT '',
    delivery_address JSONB,
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    order_items JSONB NOT NULL DEFAULT '[]'::JSONB,
    total_mrp NUMERIC DEFAULT 0,
    total_discount NUMERIC DEFAULT 0,
    delivery_fee NUMERIC DEFAULT 0,
    final_amount NUMERIC DEFAULT 0,
    order_status TEXT DEFAULT 'Pending',
    payment_method TEXT DEFAULT 'COD',
    payment_status TEXT DEFAULT 'Pending',
    payment_type TEXT DEFAULT 'Cash on Delivery',
    replacement_reason TEXT,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 8. Replace Requests Table
CREATE TABLE IF NOT EXISTS public.replace (
    id BIGSERIAL PRIMARY KEY,
    order_id TEXT,
    order_number TEXT,
    user_id TEXT NOT NULL,
    customer_name TEXT DEFAULT '',
    customer_email TEXT DEFAULT '',
    customer_phone TEXT DEFAULT '',
    delivery_address JSONB,
    full_address TEXT DEFAULT '',
    total_mrp NUMERIC DEFAULT 0,
    total_discount NUMERIC DEFAULT 0,
    delivery_fee NUMERIC DEFAULT 0,
    final_amount NUMERIC DEFAULT 0,
    order_status TEXT DEFAULT '',
    order_items JSONB DEFAULT '[]'::JSONB,
    replacement_reason TEXT DEFAULT '',
    reason TEXT DEFAULT '',
    payment_method TEXT DEFAULT '',
    payment_status TEXT DEFAULT '',
    payment_type TEXT DEFAULT '',
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    product_id TEXT DEFAULT '',
    product_name TEXT DEFAULT '',
    product_image TEXT DEFAULT '',
    price_per_unit NUMERIC DEFAULT 0,
    quantity INT DEFAULT 1,
    product_size TEXT DEFAULT '',
    status TEXT DEFAULT 'Replacement Requested',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 9. Cancel Requests Table
CREATE TABLE IF NOT EXISTS public.cancel (
    id BIGSERIAL PRIMARY KEY,
    order_id TEXT,
    order_number TEXT,
    user_id TEXT NOT NULL,
    customer_name TEXT DEFAULT '',
    customer_email TEXT DEFAULT '',
    customer_phone TEXT DEFAULT '',
    delivery_address JSONB,
    full_address TEXT DEFAULT '',
    total_mrp NUMERIC DEFAULT 0,
    total_discount NUMERIC DEFAULT 0,
    delivery_fee NUMERIC DEFAULT 0,
    final_amount NUMERIC DEFAULT 0,
    order_status TEXT DEFAULT '',
    order_items JSONB DEFAULT '[]'::JSONB,
    cancellation_reason TEXT DEFAULT '',
    reason TEXT DEFAULT '',
    payment_method TEXT DEFAULT '',
    payment_status TEXT DEFAULT '',
    payment_type TEXT DEFAULT '',
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    product_id TEXT DEFAULT '',
    product_name TEXT DEFAULT '',
    product_image TEXT DEFAULT '',
    price_per_unit NUMERIC DEFAULT 0,
    quantity INT DEFAULT 1,
    product_size TEXT DEFAULT '',
    status TEXT DEFAULT 'Cancellation Requested',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 10. Banners Table
CREATE TABLE IF NOT EXISTS public.banners (
    id BIGSERIAL PRIMARY KEY,
    image_url TEXT NOT NULL,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 11. Reviews Table
CREATE TABLE IF NOT EXISTS public.reviews (
    id BIGSERIAL PRIMARY KEY,
    product_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    user_name TEXT DEFAULT 'User',
    rating INT DEFAULT 5,
    comment TEXT DEFAULT '',
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 12. Store Delivery Config Table (Admin configurable per km delivery charge)
CREATE TABLE IF NOT EXISTS public.store_delivery_config (
    id BIGSERIAL PRIMARY KEY,
    latitude DOUBLE PRECISION NOT NULL DEFAULT 26.8467,
    longitude DOUBLE PRECISION NOT NULL DEFAULT 80.9462,
    per_km_charge DOUBLE PRECISION NOT NULL DEFAULT 7.0,
    step_km DOUBLE PRECISION NOT NULL DEFAULT 1.5,
    free_first_order BOOLEAN NOT NULL DEFAULT FALSE
);

ALTER TABLE IF EXISTS public.store_delivery_config
    ADD COLUMN IF NOT EXISTS step_km DOUBLE PRECISION NOT NULL DEFAULT 1.5;

ALTER TABLE IF EXISTS public.store_delivery_config
    ADD COLUMN IF NOT EXISTS free_first_order BOOLEAN NOT NULL DEFAULT FALSE;

-- 13. App Config Table
CREATE TABLE IF NOT EXISTS public.app_config (
    id BIGSERIAL PRIMARY KEY,
    facebook_url TEXT DEFAULT 'https://www.facebook.com',
    instagram_url TEXT DEFAULT 'https://www.instagram.com',
    contact_number TEXT DEFAULT '9696325847',
    contact_email TEXT DEFAULT 'support@upmart.com',
    about_url TEXT DEFAULT 'https://upmart-app.netlify.app/about.html',
    terms_conditions_url TEXT DEFAULT 'https://upmart-app.netlify.app/terms.html',
    privacy_policy_url TEXT DEFAULT 'https://upmart-app.netlify.app/privacy.html',
    updated_at TIMESTAMPTZ DEFAULT NOW()
);

-- 14. Notifications Table
CREATE TABLE IF NOT EXISTS public.notifications (
    id BIGSERIAL PRIMARY KEY,
    user_id TEXT,
    title TEXT DEFAULT '',
    message TEXT DEFAULT '',
    order_id TEXT DEFAULT '',
    is_read BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- 15. Serviceable Delivery Locations Table
CREATE TABLE IF NOT EXISTS public.serviceable_locations (
    id BIGSERIAL PRIMARY KEY,
    city_name TEXT NOT NULL,
    area_label TEXT DEFAULT '',
    pincode TEXT DEFAULT '',
    state_name TEXT DEFAULT '',
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    radius_km DOUBLE PRECISION DEFAULT 17.0,
    is_active BOOLEAN DEFAULT TRUE,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- ============================================================
-- Disable RLS (or allow full access for quick setup/testing)
-- Tighten with user_id = auth.uid()::text policies for production
-- ============================================================
ALTER TABLE public."Category" DISABLE ROW LEVEL SECURITY;
ALTER TABLE public."SubCategory" DISABLE ROW LEVEL SECURITY;
ALTER TABLE public."Product" DISABLE ROW LEVEL SECURITY;
ALTER TABLE public."Users" DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.cart DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.wishlist DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.orders DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.replace DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.cancel DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.banners DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.reviews DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.store_delivery_config DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_config DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications DISABLE ROW LEVEL SECURITY;
ALTER TABLE public.serviceable_locations DISABLE ROW LEVEL SECURITY;

-- ============================================================
-- Initial Seed Data (1 Test Product per Category + Config)
-- ============================================================
INSERT INTO public.app_config (facebook_url, instagram_url, contact_number, contact_email, about_url, terms_conditions_url, privacy_policy_url)
SELECT 'https://www.facebook.com', 'https://www.instagram.com', '9696325847', 'support@upmart.com',
       'https://upmart-app.netlify.app/about.html', 'https://upmart-app.netlify.app/terms.html', 'https://upmart-app.netlify.app/privacy.html'
WHERE NOT EXISTS (SELECT 1 FROM public.app_config);

INSERT INTO public.store_delivery_config (latitude, longitude, per_km_charge, step_km)
SELECT 26.8467, 80.9462, 7.0, 1.5
WHERE NOT EXISTS (SELECT 1 FROM public.store_delivery_config);

INSERT INTO public.banners (image_url)
SELECT 'https://img.freepik.com/free-vector/shopping-day-banner-with-realistic-bags-shopping-cart-gifts-boxes_1361-2983.jpg'
WHERE NOT EXISTS (SELECT 1 FROM public.banners);

INSERT INTO public."Category" (id, category_name, category_image) VALUES
    (1, 'Groceries', 'https://i.ibb.co/bj11DvP9/img-1787012011469.png'),
    (2, 'Fast Food', 'https://cdn-icons-png.flaticon.com/512/3075/3075977.png'),
    (3, 'Personal Care', 'https://i.ibb.co/yF5HXZWX/img-1787013539539.jpg'),
    (4, 'Cleaning & Household', 'https://i.ibb.co/hw611sk/img-1787060009595.png'),
    (5, 'Electronics', 'https://i.ibb.co/jPSq1JpT/img-1786904345471.jpg'),
    (6, 'Snacks & Drinks', 'https://cdn-icons-png.flaticon.com/512/2553/2553691.png')
ON CONFLICT (id) DO NOTHING;

INSERT INTO public."SubCategory" (id, category_id, sub_category_name, sub_category_image) VALUES
    (1, 1, 'Grains & Flour', 'https://i.ibb.co/8C0tBg6/img-1787012641955.jpg'),
    (2, 2, 'Pizza & Burgers', 'https://cdn-icons-png.flaticon.com/512/3595/3595458.png'),
    (3, 3, 'Bath & Body', 'https://i.ibb.co/kgXSJ8Df/img-1787013836929.jpg'),
    (4, 4, 'Dishwashing & Scrubbers', 'https://i.ibb.co/cSnBSFKy/img-edit-1787061573538.png'),
    (5, 5, 'Accessories', 'https://i.ibb.co/gbFJgSNH/img-1786905251308.png'),
    (6, 6, 'Cold Drinks & Snacks', 'https://cdn-icons-png.flaticon.com/512/2405/2405479.png')
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('public."Category"', 'id'), COALESCE((SELECT MAX(id) FROM public."Category"), 1));
SELECT setval(pg_get_serial_sequence('public."SubCategory"', 'id'), COALESCE((SELECT MAX(id) FROM public."SubCategory"), 1));

INSERT INTO public."Product" (
    "PRODUCT_ID", product_name, product_image, product_short_description, product_category,
    product_sub_category, product_price, product_main_price, product_selling_price, product_mrp,
    product_size, product_description, product_stock, product_brand, product_rating
) VALUES
    ('TEST_PROD_1', 'Aashirvaad Shudh Chakki Atta 5kg', 'https://m.media-amazon.com/images/I/91o0f+lS5PL.jpg',
     '100% Whole Wheat Atta • 5kg Pack', 'Groceries', 'Grains & Flour',
     '235', '280', '235', '280', '5 Kg', 'Fresh chakki ground whole wheat flour for soft rotis.', '25', 'Aashirvaad', '4.7'),
    ('TEST_PROD_2', 'Farmhouse Cheese Burst Pizza', 'https://img.freepik.com/free-photo/freshly-baked-pizza-with-melted-cheese_140725-4455.jpg',
     'Loaded veggies & mozzarella • Hot delivery', 'Fast Food', 'Pizza & Burgers',
     '249', '349', '249', '349', 'Medium', 'Freshly baked crust topped with bell peppers, olives, sweet corn & rich cheese.', '15', 'UP Mart Kitchen', '4.8'),
    ('TEST_PROD_3', 'Dove Cream Beauty Bathing Bar (Pack of 3)', 'https://m.media-amazon.com/images/I/51+b9oX7VGL.jpg',
     '1/4 Moisturizing Cream • Gentle Cleansing', 'Personal Care', 'Bath & Body',
     '165', '210', '165', '210', '3 x 100g', 'Nourishing bathing bar for soft and smooth skin.', '30', 'Dove', '4.6'),
    ('TEST_PROD_4', 'Vim Dishwash Liquid Gel 500ml', 'https://m.media-amazon.com/images/I/61r0F8L6tNL.jpg',
     'Lemon freshness • Tough grease removal', 'Cleaning & Household', 'Dishwashing & Scrubbers',
     '99', '125', '99', '125', '500 ml', 'Concentrated dishwash gel that removes stubborn grease effortlessly.', '20', 'Vim', '4.5'),
    ('TEST_PROD_5', 'boAt BassHeads 100 Wired Earphones', 'https://m.media-amazon.com/images/I/719elVA3FvL.jpg',
     'Super Extra Bass • In-line Mic', 'Electronics', 'Accessories',
     '349', '999', '349', '999', 'Standard', 'Hawk-inspired stylish earphones with HD sound and 1-year warranty.', '12', 'boAt', '4.4'),
    ('TEST_PROD_6', 'Lay''s Classic Salted & Pepsi Combo', 'https://m.media-amazon.com/images/I/71H6B8T3GVL.jpg',
     'Crispy Party Combo • Chilled Delivery', 'Snacks & Drinks', 'Cold Drinks & Snacks',
     '65', '85', '65', '85', 'Combo', 'Perfect snack combo for movie night and quick cravings.', '40', 'PepsiCo', '4.6')
ON CONFLICT ("PRODUCT_ID") DO NOTHING;

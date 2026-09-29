/** @type {import('tailwindcss').Config} */
export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{vue,ts}'],
  theme: {
    extend: {
      colors: {
        pulse: {
          DEFAULT: '#f97316',
          foreground: '#ffffff',
        },
      },
      fontFamily: {
        display: ['"DM Sans"', 'sans-serif'],
        body: ['Inter', 'sans-serif'],
      },
      boxShadow: {
        xs: '0 1px 2px 0 rgb(0 0 0 / 0.05)',
        sm: '0 1px 3px 0 rgb(0 0 0 / 0.08), 0 1px 2px -1px rgb(0 0 0 / 0.08)',
        md: '0 4px 8px -2px rgb(0 0 0 / 0.1), 0 2px 4px -2px rgb(0 0 0 / 0.1)',
        lg: '0 12px 24px -6px rgb(0 0 0 / 0.12), 0 4px 8px -4px rgb(0 0 0 / 0.08)',
        xl: '0 24px 48px -12px rgb(0 0 0 / 0.18), 0 8px 16px -8px rgb(0 0 0 / 0.1)',
      },
      borderRadius: {
        xs: '0.25rem',
        sm: '0.5rem',
        md: '0.75rem',
        lg: '1rem',
        xl: '1.25rem',
      },
      fontSize: {
        'display-2xl': ['1.75rem', { lineHeight: '2.25rem', fontWeight: '700', fontFamily: '"DM Sans", sans-serif' }],
        'display-xl': ['1.25rem', { lineHeight: '1.75rem', fontWeight: '700', fontFamily: '"DM Sans", sans-serif' }],
        'display-lg': ['1rem', { lineHeight: '1.5rem', fontWeight: '600', fontFamily: '"DM Sans", sans-serif' }],
        body: ['0.875rem', { lineHeight: '1.375rem', fontWeight: '400', fontFamily: 'Inter, sans-serif' }],
        caption: ['0.75rem', { lineHeight: '1.125rem', fontWeight: '400', fontFamily: 'Inter, sans-serif' }],
        overline: ['0.6875rem', { lineHeight: '1rem', fontWeight: '600', fontFamily: 'Inter, sans-serif', letterSpacing: '0.08em', textTransform: 'uppercase' }],
      },
    },
  },
  plugins: [],
}

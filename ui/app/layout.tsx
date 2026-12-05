import type { Metadata } from "next";
import "./globals.css";
import { Providers } from "@/providers/providers";

export const metadata: Metadata = {
  title: "RGPH-4 · Affectation et suivi cartographique",
  description: "Plateforme d'affectation des équipes, des paquets de cartes et de suivi de la cartographie censitaire du RGPH-4 Madagascar",
  robots: { index: false, follow: false },
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="fr" suppressHydrationWarning>
      <body className="antialiased">
        <Providers>{children}</Providers>
      </body>
    </html>
  );
}

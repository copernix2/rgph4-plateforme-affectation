-- Population projetée de la commune (projection INSTAT), importée avec la liste des communes ;
-- affichée sur le web et portée dans le cahier commune de la tablette (COM_POP_PROJ) pour les besoins de contrôle.
ALTER TABLE communes ADD COLUMN IF NOT EXISTS population_projetee integer;

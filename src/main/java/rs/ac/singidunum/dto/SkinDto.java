package rs.ac.singidunum.dto;

public record SkinDto(
        String listingId,
        Long priceCents,
        String itemName,
        String wearName,
        String marketHashName,
        String imageUrl,       // kompletan URL ka slici
        Integer defIndex,
        Integer paintIndex,
        Integer paintSeed,
        Double floatValue
) { }

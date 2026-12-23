/*
 * Copyright (c) 2019 - 2026 Seth Berrier, Kaelie Tetzlaff, Jacob Buelow, Luke Denney, Ian Anderson, Zoe Cuthrell, Blane Suess, Isaac Tesch,
 *                           Nathaniel Willius, Atlas Collins, Simon Cao, Joe Luther, Jakob Schmucki, Nathan Sunday, Joseph O'Connor
 * Copyright (c) 2019 The Regents of the University of Minnesota
 *
 * Licensed under GPLv3
 * ( http://www.gnu.org/licenses/gpl-3.0.html )
 *
 * This code is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 */

package kintsugi3d.builder.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Scanner;

public final class NumberHelper
{
    private NumberHelper()
    {
    }

    public static @Nullable Number tryNextNumber(@NotNull Scanner scanner)
    {
        if (scanner.hasNextInt())
        {
            return scanner.nextInt();
        }
        else if (scanner.hasNextLong())
        {
            return scanner.nextLong();
        }
        else if (scanner.hasNextDouble())
        {
            return scanner.nextDouble();
        }
        else if (scanner.hasNextFloat())
        {
            // Only necessary for formatting like "0.5f"
            return scanner.nextFloat();
        }
        else
        {
            return null;
        }
    }

    public static @Nullable Number convertNumber(@Nullable Number number, @NotNull Class<? extends Number> type)
    {
        if (number == null || type.isAssignableFrom(number.getClass()))
        {
            // Avoid changes if not necessary (if the types already match, or type is generic enough it doesn't matter).
            return number;
        }
        else
        {
            // If we didn't fall into the first case, then type is not assignable from number (whose type is a concrete subclass of Number).
            // Therefore, the only other possibility that can possibly be satisfied is that it is a specific subclass that we can convert to.
            // Order should not matter for these cases since only one of these type conditions can be satisfied at a time.
            if (type == Double.class)
            {
                return number.doubleValue();
            }
            else if (type == Float.class)
            {
                return number.floatValue();
            }
            else
            {
                long longValue = number.longValue();
                double doubleValue = number.doubleValue();

                // Make sure that if the number is floating-point, it can be converted to an integral value exactly.
                //noinspection FloatingPointEquality
                if ((!(number instanceof Double) && !(number instanceof Float)) ||
                    // Long.MAX_VALUE is a special edge case that is not representable as a double
                    // but passes the equality test due to how Long.MAX_VALUE is rounded up to a double.
                    // Long.MIN_VALUE is ambiguous between truly equalling -2^63,
                    // or a lower number like -2^63 - 1 which is forced to a double but rounds to -2^63.
                    // The asymmetry of checking longs at the lower bound and doubles at the upper bound
                    // is necessary due to the fact that -2^63 is exactly representable as a double, while 2^63 - 1 is not.
                    // This does mean that Long.MIN_VALUE represented as a double cannot go through this conversion,
                    // despite being technically numerically equal.
                    // Hence the range that can be converted from double to long is the symmetric bounds [-2^63+1024, 2^63-1024]
                    // (excluding numbers unrepresentable as a double due to rounding).
                    ((double)longValue == doubleValue && longValue != Long.MIN_VALUE && doubleValue != (double)Long.MAX_VALUE))
                {
                    if (type == Long.class)
                    {
                        return longValue;
                    }
                    else if (type == Integer.class)
                    {
                        return longValue >= Integer.MIN_VALUE && longValue <= Integer.MAX_VALUE ? number.intValue() : null;
                    }
                    else if (type == Short.class)
                    {
                        return longValue >= Short.MIN_VALUE && longValue <= Short.MAX_VALUE ? number.shortValue() : null;
                    }
                    else if (type == Byte.class)
                    {
                        return longValue >= Byte.MIN_VALUE && longValue <= Byte.MAX_VALUE ? number.byteValue() : null;
                    }
                }

                // Failure case
                return null;
            }
        }
    }

    public static @Nullable Enum<?> parseEnum(String value, @SuppressWarnings("rawtypes") @NotNull Class<? extends Enum> type)
    {
        try
        {
            //noinspection unchecked
            return Enum.valueOf(type, value);
        }
        catch (IllegalArgumentException e)
        {
            if ("null".equals(value))
            {
                // Special case if the enum value is null and that's not a recognized value for this enum type.
                return null;
            }
            else
            {
                throw e;
            }
        }
    }
}
